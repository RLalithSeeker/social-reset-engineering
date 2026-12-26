package com.socialreset.app.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Ease
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.thread.thread
import com.socialreset.app.ui.thread.wraps
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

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
    val person = LocalField.current == Field.Indigo
    val fill by animateColorAsState(
        when {
            selected -> if (person) Dye.indigo else Dye.madderTint
            pressed -> Dye.sunken
            else -> Color.Transparent
        },
        tween(180, easing = Ease.standard), label = "chip",
    )
    val ink = if (!selected) Dye.ink else if (person) Dye.onStrong else Dye.madderDeep
    Row(
        modifier.focusRing(focused).clip(CircleShape).background(fill)
            .then(if (selected) Modifier else Modifier.border(1.5.dp, if (person) Dye.indigo else Dye.outline, CircleShape))
            .selectable(selected, source, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val mark = if (selected) R.drawable.ic_check else icon
        if (mark != null) Icon(painterResource(mark), null, Modifier.size(18.dp), tint = ink)
        Text(text, style = SrType.label, color = ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) = FlowRow(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

@Composable
fun Segment(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().background(Dye.sunken, CircleShape).padding(horizontal = 4.dp).selectableGroup(),
) {
    options.forEachIndexed { i, option ->
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val fill by animateColorAsState(
            if (i == selected) Dye.raised else Dye.sunken, tween(180, easing = Ease.standard), label = "segment",
        )
        Box(
            Modifier.weight(1f)
                .selectable(i == selected, source, null, role = Role.Tab) { onSelect(i) }
                .padding(vertical = 4.dp).focusRing(focused).clip(CircleShape).background(fill)
                .heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) { Text(option, style = SrType.label, textAlign = TextAlign.Center) }
    }
}

/** A round button that repeats while it is held. */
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
    val light = LocalField.current == Field.Ground || LocalField.current == Field.Raised
    Box(
        Modifier.size(if (large) 56.dp else 48.dp).focusRing(focused).clip(CircleShape)
            .background(if (light) (if (pressed) Dye.line else Dye.sunken) else (if (pressed) Dye.sunken else Dye.raised))
            .clickable(source, ripple(), enabled = enabled, role = Role.Button) {
                if (repeated.value) repeated.value = false else step()
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(if (large) 24.dp else 20.dp), tint = if (enabled) Dye.ink else Dye.outline)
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
    Text(label, Modifier.weight(1f).clearAndSetSemantics { }, style = SrType.title)
    StepperFrame(value, onChange, range, label, Modifier.weight(2f), step, large = false) {
        Text(
            text, Modifier.weight(1f).spokenValue(label, text),
            style = SrType.headlineSmall.tnum().capScale(1.15f), textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
        )
    }
}

@Composable
private fun SwitchFace(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier, enabled: Boolean) = Switch(
    checked, onChange, modifier,
    thumbContent = if (checked) {
        { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp)) }
    } else null,
    enabled = enabled,
    colors = SwitchDefaults.colors(
        checkedThumbColor = Dye.onStrong,
        checkedTrackColor = Dye.madder,
        checkedIconColor = Dye.madder,
        uncheckedThumbColor = Dye.outline,
        uncheckedTrackColor = Dye.sunken,
        uncheckedBorderColor = Dye.outline,
        disabledCheckedThumbColor = Dye.inkSoft,
        disabledCheckedTrackColor = Dye.sunken,
        disabledCheckedIconColor = Dye.sunken,
        disabledUncheckedThumbColor = Dye.outline,
        disabledUncheckedTrackColor = Dye.sunken,
        disabledUncheckedBorderColor = Dye.sunken,
    ),
)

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
) = Row(
    modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 64.dp).padding(vertical = 14.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = SrType.title)
        if (detail != null) Small(detail)
    }
    SwitchFace(checked, null, Modifier, enabled)
}

@Composable
fun DayToggles(days: Set<Int>, onChange: (Set<Int>) -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth()) {
    for (day in DayOfWeek.entries) {
        val on = day.value in days
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        Box(
            Modifier.weight(1f).height(48.dp)
                .toggleable(on, source, null, role = Role.Checkbox) { onChange(if (it) days + day.value else days - day.value) }
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(42.dp).focusRing(focused).clip(CircleShape)
                    .then(if (on) Modifier.background(Dye.madder) else Modifier.border(1.5.dp, Dye.outline, CircleShape)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name.take(1), Modifier.clearAndSetSemantics { },
                    style = SrType.label.capScale(1.3f), color = if (on) Dye.onStrong else Dye.ink,
                )
            }
        }
    }
}

@Composable
fun RadioRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Row(
        modifier.fillMaxWidth().focusRing(focused, 8.dp)
            .selectable(selected, source, ripple(), role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 60.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).border(if (selected) 8.dp else 2.dp, if (selected) Dye.ink else Dye.outline, CircleShape)
        )
        Text(title, Modifier.weight(1f), style = SrType.title)
        Small(detail, textAlign = TextAlign.End)
    }
}

/** Five wraps on one line; the ones up to [value] are tied. */
@Composable
fun StrictnessPicker(value: Int, onChange: (Int) -> Unit, names: List<String>, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(64.dp)) {
        Canvas(Modifier.matchParentSize()) {
            val d = 1.dp.toPx()
            thread(Offset(6 * d, center.y), Offset(size.width - 6 * d, center.y), Dye.ink, 3 * d)
            for (i in 0 until 5) {
                val on = i < value
                wraps(size.width * (i + .5f) / 5, center.y, (if (on) 7 else 4) * d, if (on) Dye.ink else Dye.outline, if (on) 1.15f else 1.5f)
            }
        }
        Row(Modifier.matchParentSize().selectableGroup()) {
            for (i in 1..5) {
                val source = remember { MutableInteractionSource() }
                val focused by source.collectIsFocusedAsState()
                val words = stringResource(R.string.a_strictness_of, i, names.getOrElse(i - 1) { "" })
                Box(
                    Modifier.weight(1f).fillMaxHeight().focusRing(focused, 16.dp).clip(CardShape)
                        .selectable(i == value, source, ripple(), role = Role.RadioButton) { onChange(i) }
                        .semantics { contentDescription = words },
                )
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
                if (label != null) Text(label, Modifier.padding(bottom = 6.dp), style = SrType.label)
                val edge = if (error != null) Dye.rust else if (focused) Dye.madder else Dye.outline
                Row(
                    Modifier.fillMaxWidth().background(if (enabled) Dye.raised else Dye.sunken, CardShape)
                        .border(if (error != null || focused) 2.dp else 1.5.dp, edge, CardShape)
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
