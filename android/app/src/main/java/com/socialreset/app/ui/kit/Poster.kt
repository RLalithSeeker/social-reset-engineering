package com.socialreset.app.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField

/**
 * One field, one drawing, one decision: the drawing takes the room above, words and buttons sit in reach
 * of the thumb. In landscape they stand side by side. [art] fills the width; [header] goes above it.
 */
@Composable
fun PosterScreen(
    field: Field,
    art: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = CompositionLocalProvider(LocalField provides field) {
    BarIcons(field.dark)
    BoxWithConstraints(modifier.fillMaxSize().background(field.brush).imePadding().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val height = maxHeight
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { art() }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height)
                        .padding(start = 24.dp, end = 28.dp, top = 12.dp, bottom = 12.dp),
                    Arrangement.Center,
                ) {
                    header?.invoke(this)
                    content()
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                header?.let { Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp), content = it) }
                Spacer(Modifier.weight(1f))
                art()
                Spacer(Modifier.weight(1f))
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), content = content)
            }
        }
    }
}
