package com.socialreset.app.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.crew.AppIcons
import com.socialreset.app.ui.crew.Ribbon
import com.socialreset.app.ui.crew.native
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import kotlinx.coroutines.delay

/** [first]: it opens a sheet, which has its own room above. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, first: Boolean = false) =
    Text(text, modifier.padding(top = if (first) 4.dp else 32.dp, bottom = 12.dp).semantics { heading() }, color = LocalField.current.ink, style = SrType.headlineSmall)

@Composable
fun Headline(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, color = LocalField.current.ink, style = SrType.headline)

@Composable
fun Body(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, textAlign: TextAlign? = null) =
    Text(text, modifier, color = if (color == Color.Unspecified) LocalField.current.ink else color, style = SrType.body, textAlign = textAlign)

@Composable
fun Small(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, textAlign: TextAlign? = null) {
    val quiet = LocalField.current.inkSoft
    Text(text, modifier, color = if (color == Color.Unspecified) quiet else color, style = SrType.small, textAlign = textAlign)
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(LocalField.current.ink.copy(alpha = .12f)))

@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    below: (@Composable () -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(if (onClick != null) Modifier.sink(source) else Modifier).focusRing(focused, 12.dp)
                .then(
                    if (onClick != null) Modifier.clickable(source, null, role = Role.Button, onClick = rememberGuarded(onClick))
                    else Modifier.semantics(mergeDescendants = true) { }
                )
                .heightIn(min = 64.dp).padding(vertical = 14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, color = LocalField.current.ink, style = SrType.title)
                below?.invoke()
                if (detail != null) Small(detail)
            }
            if (chevron) Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp), tint = LocalField.current.inkSoft)
        }
        trailing?.invoke()
    }
}

@Composable
fun AppPickRow(app: AppRef, detail: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox) { onClick() }.heightIn(min = 64.dp).padding(vertical = 12.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    AppIcon(app.packageName, app.label)
    Column(Modifier.weight(1f)) {
        Text(app.label, color = LocalField.current.ink, style = SrType.title)
        if (detail != null) Small(detail)
    }
    val grown by animateFloatAsState(if (selected) 1f else 0f, Springs.bouncy(), label = "check")
    val box = RoundedCornerShape(11.dp)
    Box(Modifier.size(30.dp).border(2.dp, Dye.outline, box), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(30.dp).graphicsLayer { scaleX = grown; scaleY = grown; alpha = grown.coerceIn(0f, 1f) }.background(Dye.madder, box),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = Dye.onStrong) }
    }
}

enum class StripKind(internal val fill: Color, internal val tint: Color, internal val ink: Color, @DrawableRes internal val icon: Int) {
    Pass(Dye.leafTint, Dye.leaf, Dye.ink, R.drawable.ic_state_pass),
    Problem(Dye.rustTint, Dye.rust, Dye.ink, R.drawable.ic_warning),
    Offline(Dye.sunken, Dye.ink, Dye.ink, R.drawable.ic_offline),
    Emergency(Dye.ink, Dye.onStrong, Dye.onStrong, R.drawable.ic_state_cut),
}

/** One thing worth knowing right now. [title] is the fact, [text] the rest of the sentence. */
@Composable
fun Strip(
    kind: StripKind,
    title: String,
    modifier: Modifier = Modifier,
    text: String = "",
    @DrawableRes icon: Int? = null,
    action: String? = null,
    onAction: () -> Unit = {},
) = Row(
    modifier.fillMaxWidth().background(kind.fill, CardShape)
        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (action == null) 14.dp else 2.dp),
    Arrangement.spacedBy(12.dp),
) {
    Icon(painterResource(icon ?: kind.icon), null, Modifier.size(24.dp), tint = kind.tint)
    Column(Modifier.weight(1f)) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
                if (text.isNotEmpty()) append(" $text")
            },
            color = kind.ink, style = SrType.body.copy(fontFeatureSettings = "tnum"),
        )
        if (action != null) {
            Box(
                Modifier.clickable(role = Role.Button, onClick = rememberGuarded(onAction)).heightIn(min = 48.dp).padding(end = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(action, style = SrType.label.copy(textDecoration = TextDecoration.Underline), color = kind.ink) }
        }
    }
}

@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier) = Row(
    modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp),
) {
    Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(20.dp), tint = Dye.rust)
    Text(text, style = SrType.small, color = Dye.rust, fontWeight = FontWeight.SemiBold)
}

enum class CardState(internal val field: Field) { Pass(Field.Raised), Hold(Field.Turmeric), Person(Field.Indigo) }

/** The clasp on the upper edge tells the state without colour: open, shut, or two linked. */
@Composable
fun StateCard(state: CardState, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    CompositionLocalProvider(LocalField provides state.field) {
        Column(
            modifier.padding(top = 22.dp).fillMaxWidth().drawBehind { clasp(state) }.footing(26.dp).clip(CardShape).background(state.field.brush)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            content = content,
        )
    }

private fun DrawScope.clasp(state: CardState) {
    val d = 1.dp.toPx()
    fun arch(x: Float, lift: Float, lean: Float) = rotate(lean, Offset(x + 13 * d, 0f)) {
        native {
            val ribbon = Ribbon()
            for (i in 0..16) {
                val a = Math.PI.toFloat() * (1 - i / 16f)
                ribbon.add(x + kotlin.math.cos(a) * 13 * d, 6 * d - lift - kotlin.math.sin(a) * 20 * d)
            }
            ribbon.draw(this, 8 * d, 7f, flat = true)
        }
    }
    when (state) {
        CardState.Pass -> arch(44 * d, 5 * d, 24f)
        CardState.Hold -> arch(44 * d, 0f, 0f)
        CardState.Person -> {
            arch(44 * d, 0f, 0f)
            arch(62 * d, 0f, 0f)
        }
    }
}

@Composable
fun PlainCard(
    modifier: Modifier = Modifier,
    color: Color = Dye.raised,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = CompositionLocalProvider(LocalField provides if (color == Dye.raised) Field.Raised else LocalField.current) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val touch = if (onClick == null) Modifier else Modifier.clickable(source, null, role = Role.Button, onClick = rememberGuarded(onClick))
    Column(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.sink(source) else Modifier).focusRing(focused, 26.dp)
            .footing(26.dp, strength = if (color.alpha < 1f) 0f else .03f, drop = 5.dp).clip(CardShape).background(color).then(touch).padding(20.dp),
        content = content,
    )
}

/** The launcher icon, or the first letter when the app is gone. Decorative: the name is always next to it. */
@Composable
fun AppIcon(packageName: String, label: String, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val context = LocalContext.current
    val entry by produceState(AppIcons.cached(packageName), packageName) { value = AppIcons.load(context, packageName) }
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * .28f)).background(Dye.sunken).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        val image = entry?.image
        if (image != null) Image(image, null, Modifier.size(size))
        else if (entry != null) Text(label.take(1).uppercase(), color = Dye.ink, style = SrType.title.capScale(1f))
    }
}

@Composable
fun AppIconStack(apps: List<AppRef>, modifier: Modifier = Modifier, max: Int = 3) {
    val behind = LocalField.current.color
    Row(modifier, Arrangement.spacedBy((-12).dp)) {
        val ring = Modifier.background(behind, RoundedCornerShape(14.dp)).padding(2.dp)
        apps.take(max).forEach { AppIcon(it.packageName, it.label, ring) }
        if (apps.size > max) {
            Box(
                ring.size(44.dp).background(Dye.sunken, RoundedCornerShape(12.dp)).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { Text("+${apps.size - max}", style = SrType.small.capScale(1f), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun Skeleton(modifier: Modifier = Modifier) = Box(modifier.background(LocalField.current.ink.copy(alpha = .08f), RoundedCornerShape(14.dp)))

/** Short loads never flash a skeleton. */
@Composable
fun rememberDelayed(loading: Boolean): Boolean {
    var late by remember(loading) { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (loading) {
            delay(400)
            late = true
        }
    }
    return loading && late
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SrSheet(onDismiss: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
    containerColor = Dye.raised,
    contentColor = Dye.ink,
    scrimColor = Dye.ink.copy(alpha = .4f),
    dragHandle = { Box(Modifier.padding(top = 12.dp, bottom = 16.dp).size(44.dp, 6.dp).background(Dye.line, CircleShape)) },
) {
    CompositionLocalProvider(LocalField provides Field.Raised, LocalContentColor provides Dye.ink) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Text(title, Modifier.semantics { heading() }, style = SrType.headlineSmall)
            content()
        }
    }
}
