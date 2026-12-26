package com.socialreset.app.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale

/** Reading width on tablets and in landscape. */
private val MaxContent = 600.dp

@Composable
fun TabScreen(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    dock: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Frame(modifier, Field.Ground, dock, true, content) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        Headline(title, Modifier.weight(1f))
        actions()
    }
}

@Composable
fun PageScreen(
    title: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    field: Field = Field.Ground,
    actions: @Composable RowScope.() -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    dock: (@Composable ColumnScope.() -> Unit)? = null,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) = Frame(modifier, field, dock, scroll, content) {
    if (header != null) {
        header()
    } else if (title != null || onBack != null) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp)
                .padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            if (onBack != null) SrIconButton(R.drawable.ic_back, stringResource(R.string.a_back), onBack)
            Text(title.orEmpty(), Modifier.weight(1f).semantics { heading() }, style = SrType.headlineSmall)
            actions()
        }
    }
}

@Composable
private fun Frame(
    modifier: Modifier,
    field: Field,
    dock: (@Composable ColumnScope.() -> Unit)?,
    scroll: Boolean,
    content: @Composable ColumnScope.() -> Unit,
    top: @Composable () -> Unit,
) = CompositionLocalProvider(LocalField provides field) {
    Column(
        modifier.fillMaxSize().background(field.color).imePadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.widthIn(max = MaxContent)) { top() }
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = MaxContent).fillMaxWidth()) {
            val inner = Modifier.padding(horizontal = 20.dp)
                .then(if (dock == null) Modifier.navigationBarsPadding().padding(bottom = if (scroll) 28.dp else 0.dp) else Modifier)
            if (scroll) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).then(inner), content = content)
            } else {
                Column(Modifier.fillMaxSize().then(inner), content = content)
            }
        }
        if (dock != null) {
            Column(
                Modifier.widthIn(max = MaxContent).fillMaxWidth().navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                content = dock,
            )
        }
    }
}

data class BarItem(val label: String, @DrawableRes val icon: Int)

@Composable
fun BottomBar(items: List<BarItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().background(Dye.raised)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .heightIn(min = 80.dp).padding(horizontal = 4.dp).selectableGroup(),
    verticalAlignment = Alignment.CenterVertically,
) {
    items.forEachIndexed { i, item ->
        val on = i == selected
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        Column(
            Modifier.weight(1f).selectable(on, source, null, role = Role.Tab) { onSelect(i) }
                .heightIn(min = 56.dp),
            Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            val tint = if (on) Dye.ink else Dye.inkSoft
            Box(
                Modifier.size(60.dp, 32.dp).focusRing(focused).clip(CircleShape).background(if (on) Dye.madderTint else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(item.icon), null, Modifier.size(24.dp), tint = tint) }
            Text(item.label, style = SrType.nav.capScale(1.15f), color = tint, maxLines = 1)
        }
    }
}
