package com.socialreset.app.ui.crew

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.kit.sink
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.reducedMotion
import kotlinx.coroutines.delay

/** All eight. Still pictures, of which one at a time wakes up, so the grid costs as much as one creature. */
@Composable
fun KeeperPicker(selected: Personality, onSelect: (Personality) -> Unit, name: (Personality) -> String, modifier: Modifier = Modifier) {
    val all = Personality.entries
    val haptics = rememberHaptics()
    val calm = reducedMotion()
    var awake by remember { mutableIntStateOf(-1) }
    LaunchedEffect(selected, calm) {
        awake = -1
        if (calm) return@LaunchedEffect
        delay(900)
        while (true) {
            awake = (awake + 1) % all.size
            if (all[awake] == selected) awake = (awake + 1) % all.size
            delay(2600)
        }
    }
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 4
    Column(modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(10.dp)) {
        all.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                row.forEach { personality ->
                    Tile(personality, name(personality), personality == selected, all.indexOf(personality) == awake, Modifier.weight(1f)) {
                        haptics.play(Feel.Snap)
                        onSelect(personality)
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(personality: Personality, name: String, on: Boolean, awake: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = personality.look
    val source = remember { MutableInteractionSource() }
    val grow by animateFloatAsState(if (on) 1.06f else 1f, Springs.bouncy(), label = "tile")
    val shape = RoundedCornerShape(24.dp)
    val ink = LocalField.current.ink
    Column(
        modifier.sink(source).selectable(on, source, null, role = Role.RadioButton, onClick = onClick),
        Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
    ) {
        KeeperThumb(
            look,
            Modifier.fillMaxWidth().aspectRatio(.86f).graphicsLayer { scaleX = grow; scaleY = grow }
                .clip(shape).background(Brush.verticalGradient(listOf(look.fieldLit, look.field)))
                .then(if (on) Modifier.border(3.dp, ink, shape) else Modifier)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 5.dp),
            awake,
        )
        Text(name, style = SrType.nav, color = ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
