package com.socialreset.app.ui.kit

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.reducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The physical press of every control: it is squeezed, gets a little wider and springs back past its shape. */
fun Modifier.sink(source: InteractionSource): Modifier = composed {
    val calm = reducedMotion()
    val press = remember { Animatable(0f) }
    LaunchedEffect(source, calm) {
        if (calm) return@LaunchedEffect
        source.interactions.collect {
            when (it) {
                is PressInteraction.Press -> launch { press.animateTo(1f, Springs.press()) }
                is PressInteraction.Release, is PressInteraction.Cancel -> launch { press.animateTo(0f, spring(.38f, 420f)) }
            }
        }
    }
    graphicsLayer {
        val v = press.value
        scaleX = 1 + .022f * v
        scaleY = 1 - .07f * v
        translationY = 2.dp.toPx() * v
    }
}

/** Springs in once from below, [index] by [index]. */
fun Modifier.arrive(index: Int = 0): Modifier = composed {
    val calm = reducedMotion()
    var there by rememberSaveable { mutableStateOf(calm) }
    val way = remember { Animatable(if (there) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!there) {
            delay(40L * index.coerceAtMost(10))
            there = true
            way.animateTo(1f, spring(.68f, 260f))
        } else way.snapTo(1f)
    }
    graphicsLayer {
        val v = way.value
        alpha = (v * 2).coerceIn(0f, 1f)
        translationY = (1 - v) * 34.dp.toPx()
        val s = .94f + .06f * v
        scaleX = s
        scaleY = s
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalJourney = compositionLocalOf<SharedTransitionScope?> { null }
internal val LocalPage = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The same [key] on two screens: the thing flies from one to the other. Outside of the app shell it does nothing. */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.travels(key: String): Modifier = composed {
    val journey = LocalJourney.current
    val page = LocalPage.current
    if (journey == null || page == null || reducedMotion()) Modifier
    else with(journey) {
        Modifier.sharedBounds(rememberSharedContentState(key), page, boundsTransform = { _, _ -> spring(.78f, 300f) })
    }
}

/** A soft foot of shadow in the colour of the ink, not of soot. Drawn, not blurred. */
internal fun Modifier.footing(radius: Dp, color: Color = Dye.ink, strength: Float = .045f, drop: Dp = 7.dp): Modifier = drawBehind {
    val r = radius.toPx()
    for (i in 1..4) {
        val down = drop.toPx() * i / 4
        val narrow = drop.toPx() * (.9f - i * .28f)
        drawRoundRect(
            color.copy(alpha = strength), Offset(narrow, down), Size((size.width - 2 * narrow).coerceAtLeast(0f), size.height), CornerRadius(r),
        )
    }
}
