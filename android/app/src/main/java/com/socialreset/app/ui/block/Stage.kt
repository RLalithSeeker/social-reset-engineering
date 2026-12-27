package com.socialreset.app.ui.block

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperItem
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.Scene
import com.socialreset.app.ui.crew.SceneKind
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.BarIcons
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Ease
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.reducedMotion
import kotlin.math.hypot
import kotlin.math.sin

/** A place whose weather can change under the same actors: the new one floods out from where the Keeper sits. */
@Composable
internal fun FloodScene(kind: SceneKind, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var under by remember { mutableStateOf(kind) }
    val flood = remember(kind) { Animatable(if (under == kind) 1f else 0f) }
    val still = reducedMotion()
    LaunchedEffect(kind) {
        flood.animateTo(1f, tween(620, easing = Ease.standard))
        under = kind
    }
    val edge = remember { Path() }
    BarIcons(kind.field.dark)
    Box(modifier.fillMaxSize()) {
        if (under != kind) Scene(under, Modifier.fillMaxSize())
        Scene(
            kind,
            Modifier.fillMaxSize().drawWithContent {
                val part = flood.value
                if (part >= 1f || still) {
                    drawContent()
                } else {
                    val heart = Offset(size.width / 2, size.height * .56f)
                    edge.rewind()
                    edge.addOval(Rect(heart, hypot(size.width, size.height) * .75f * part))
                    clipPath(edge) { this@drawWithContent.drawContent() }
                }
            },
        )
        CompositionLocalProvider(LocalField provides kind.field, LocalContentColor provides kind.field.ink, content = content)
    }
}

/** The keyboard is open. Not isImeVisible: that one says true until the first insets arrive. */
@Composable
internal fun rememberTyping(): Boolean {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    return typing
}

/**
 * Words above, creatures in the middle, hands below. The middle takes the room that is left, never less than [least],
 * so a keyboard makes the Keeper smaller instead of hiding it. Sideways the creatures stand on the left.
 */
@Composable
internal fun Stage(
    words: @Composable ColumnScope.() -> Unit,
    creatures: @Composable () -> Unit,
    hands: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    least: Dp = 180.dp,
) = BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding()) {
    val room = constraints.maxHeight
    val sideways = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Layout(
        contents = listOf({ Column(content = words) }, { Box { creatures() } }, { Column(content = hands) }),
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
    ) { (above, middle, below), constraints ->
        val margin = 20.dp.roundToPx()
        val top = 16.dp.roundToPx()
        val bottom = 12.dp.roundToPx()
        val width = constraints.maxWidth
        val side = if (sideways) width / 2 else width
        val column = Constraints.fixedWidth((side - 2 * margin).coerceIn(0, 560.dp.roundToPx()))
        val head = above.first().measure(column)
        val feet = below.first().measure(column)
        val texts = top + head.height + feet.height + bottom
        val stage = if (sideways) room else maxOf(room - texts, least.roundToPx())
        val body = middle.first().measure(Constraints.fixed(side, stage))
        val height = if (sideways) maxOf(room, texts) else texts + stage
        layout(width, height) {
            val x = width - side + (side - head.width) / 2
            if (sideways) {
                body.place(0, 0)
                val y = top + (height - texts) / 2
                head.place(x, y)
                feet.place(x, y + head.height)
            } else {
                body.place(0, top + head.height)
                head.place(x, top)
                feet.place(x, top + head.height + stage)
            }
        }
    }
}

/** As tall as the room allows, up to [tallest], with the right proportions for a creature and its tail. */
internal fun Modifier.standing(tallest: Dp): Modifier =
    heightIn(max = tallest).fillMaxHeight().aspectRatio(.8f, matchHeightConstraintsFirst = true)

/** Another person's creature. It waddles in from the right, once, and lands with a nod. */
@Composable
internal fun Visitor(
    look: KeeperLook,
    modifier: Modifier = Modifier,
    pose: Pose = Pose.Wave,
    mood: Mood = Mood.Calm,
    item: KeeperItem? = null,
    description: String? = null,
) {
    val state = rememberKeeperState()
    val haptics = rememberHaptics()
    val away = remember { Animatable(1f) }
    LaunchedEffect(look) {
        state.lookAt(-1f, 0f)
        away.animateTo(0f, Springs.soft())
        haptics.play(Feel.Soft)
        state.land()
        state.say(900)
    }
    Keeper(
        look,
        modifier.graphicsLayer {
            translationX = away.value * size.width * 1.7f
            rotationZ = sin(away.value * 16f) * 5f * away.value.coerceIn(0f, 1f)
        },
        pose, mood, item = item, state = state, description = description,
    )
}
