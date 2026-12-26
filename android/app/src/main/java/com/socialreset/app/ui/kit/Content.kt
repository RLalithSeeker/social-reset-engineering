package com.socialreset.app.ui.kit

import android.util.LruCache
import androidx.annotation.DrawableRes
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
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.core.graphics.drawable.toBitmap
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.thread.thread
import com.socialreset.app.ui.thread.wraps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 32.dp, bottom = 12.dp).semantics { heading() }, style = SrType.headlineSmall)

@Composable
fun Headline(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = SrType.headline)

@Composable
fun Body(text: String, modifier: Modifier = Modifier, color: Color = Dye.ink, textAlign: TextAlign? = null) =
    Text(text, modifier, color = color, style = SrType.body, textAlign = textAlign)

@Composable
fun Small(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, textAlign: TextAlign? = null) {
    val quiet = if (LocalField.current == Field.Turmeric) Dye.ink else Dye.inkSoft
    Text(text, modifier, color = if (color == Color.Unspecified) quiet else color, style = SrType.small, textAlign = textAlign)
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Dye.line))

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
            Modifier.weight(1f).focusRing(focused, 8.dp)
                .then(
                    if (onClick != null) Modifier.clickable(source, ripple(), role = Role.Button, onClick = rememberGuarded(onClick))
                    else Modifier.semantics(mergeDescendants = true) { }
                )
                .heightIn(min = 64.dp).padding(vertical = 14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, style = SrType.title)
                below?.invoke()
                if (detail != null) Small(detail)
            }
            if (chevron) Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp))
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
        Text(app.label, style = SrType.title)
        if (detail != null) Small(detail)
    }
    val box = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(28.dp).then(if (selected) Modifier.background(Dye.madder, box) else Modifier.border(2.dp, Dye.outline, box)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = Dye.onStrong)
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

/** The line around the card tells the state without colour: open below, wrapped above, or double. */
@Composable
fun StateCard(state: CardState, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    CompositionLocalProvider(LocalField provides state.field) {
        Column(
            modifier.padding(top = if (state == CardState.Hold) 12.dp else 2.dp).fillMaxWidth()
                .drawWithContent { drawContent(); outline(state) }
                .clip(CardShape).background(state.field.color)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            content = content,
        )
    }

private fun ContentDrawScope.outline(state: CardState) {
    val d = 1.dp.toPx()
    val r = 16 * d
    when (state) {
        CardState.Pass -> thread(openOutline(size.width, size.height, r, 38 * d), Dye.madder, 3 * d)
        CardState.Hold -> {
            drawRoundRect(Dye.ink, cornerRadius = CornerRadius(r), style = Stroke(3 * d))
            wraps(center.x, 0f, 5 * d, Dye.ink, 1.1f)
        }
        CardState.Person -> {
            drawRoundRect(Dye.indigo, cornerRadius = CornerRadius(r), style = Stroke(2 * d))
            drawRoundRect(
                Dye.indigo, Offset(6 * d, 6 * d), Size(size.width - 12 * d, size.height - 12 * d),
                CornerRadius(10 * d), Stroke(2 * d),
            )
        }
    }
}

private fun openOutline(w: Float, h: Float, r: Float, gap: Float) = Path().apply {
    moveTo(w / 2 + gap, h)
    lineTo(w - r, h)
    arcTo(Rect(w - 2 * r, h - 2 * r, w, h), 90f, -90f, false)
    lineTo(w, r)
    arcTo(Rect(w - 2 * r, 0f, w, 2 * r), 0f, -90f, false)
    lineTo(r, 0f)
    arcTo(Rect(0f, 0f, 2 * r, 2 * r), -90f, -90f, false)
    lineTo(0f, h - r)
    arcTo(Rect(0f, h - 2 * r, 2 * r, h), 180f, -90f, false)
    lineTo(w / 2 - gap, h)
}

@Composable
fun PlainCard(modifier: Modifier = Modifier, color: Color = Dye.raised, content: @Composable ColumnScope.() -> Unit) =
    CompositionLocalProvider(LocalField provides if (color == Dye.raised) Field.Raised else LocalField.current) {
        Column(modifier.fillMaxWidth().background(color, CardShape).padding(20.dp), content = content)
    }

private object Icons {
    /** Null inside [Entry] means: looked, there is none. */
    class Entry(val image: ImageBitmap?)

    val cache = LruCache<String, Entry>(120)
}

/** The launcher icon, or the first letter when the app is gone. Decorative: the name is always next to it. */
@Composable
fun AppIcon(packageName: String, label: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val packages = LocalContext.current.packageManager
    val entry by produceState(Icons.cache.get(packageName), packageName) {
        value = Icons.cache.get(packageName) ?: withContext(Dispatchers.IO) {
            Icons.Entry(runCatching { packages.getApplicationIcon(packageName).toBitmap(144, 144).asImageBitmap() }.getOrNull())
        }.also { Icons.cache.put(packageName, it) }
    }
    Box(
        modifier.size(size).clip(RoundedCornerShape(8.dp)).background(Dye.sunken).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        val image = entry?.image
        if (image != null) Image(image, null, Modifier.size(size))
        else if (entry != null) Text(label.take(1).uppercase(), style = SrType.title.capScale(1f))
    }
}

@Composable
fun AppIconStack(apps: List<AppRef>, modifier: Modifier = Modifier, max: Int = 3) {
    val behind = LocalField.current.color
    Row(modifier, Arrangement.spacedBy((-12).dp)) {
        val ring = Modifier.background(behind, RoundedCornerShape(10.dp)).padding(2.dp)
        apps.take(max).forEach { AppIcon(it.packageName, it.label, ring) }
        if (apps.size > max) {
            Box(
                ring.size(40.dp).background(Dye.sunken, RoundedCornerShape(8.dp)).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { Text("+${apps.size - max}", style = SrType.small.capScale(1f), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun Skeleton(modifier: Modifier = Modifier) = Box(modifier.background(Dye.sunken, RoundedCornerShape(8.dp)))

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
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    containerColor = Dye.raised,
    contentColor = Dye.ink,
    scrimColor = Dye.ink.copy(alpha = .4f),
    dragHandle = { Box(Modifier.padding(top = 12.dp, bottom = 16.dp).size(32.dp, 4.dp).background(Dye.outline, CircleShape)) },
) {
    CompositionLocalProvider(LocalField provides Field.Raised, LocalContentColor provides Dye.ink) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Text(title, Modifier.semantics { heading() }, style = SrType.headlineSmall)
            content()
        }
    }
}
