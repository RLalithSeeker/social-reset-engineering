package com.socialreset.app.ui.shell

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.crew.Ribbon
import com.socialreset.app.ui.crew.Spring
import com.socialreset.app.ui.crew.native
import com.socialreset.app.ui.crew.rememberTicker
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.focusRing
import com.socialreset.app.ui.kit.footing
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.kit.sink
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.reducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BarItem(val label: String, @DrawableRes val icon: Int)

/** How much of a page the bar covers, without the system's own bar below it. */
internal val BarRoom = 92.dp

private val BarShape = RoundedCornerShape(30.dp)

/** The selected tab is a padlock. Its two feet have their own springs, so the shackle walks over like an inchworm. */
private class Walker(private val calm: Boolean) {
    val a = Spring(-1f, 300f, 21f)
    val b = Spring(-1f, 300f, 21f)
    private var x = -1f
    /** Width of one tab, set while drawing. */
    var cell = 72f

    fun centerOf(i: Int) = cell * (i + .5f)

    fun goTo(next: Float) {
        if (next == x) return
        if (x < 0 || calm) {
            a.set(next - FOOT)
            b.set(next + FOOT)
        } else {
            val right = next > x
            (if (right) b else a).tune(380f, 25f)
            (if (right) a else b).tune(130f, 16f)
            a.to = next - FOOT
            b.to = next + FOOT
        }
        x = next
    }

    fun step() {
        a.step(calm)
        b.step(calm)
    }

    val resting: Boolean get() = abs(a.v - a.to) < .1f && abs(b.v - b.to) < .1f && abs(a.speed) < 1 && abs(b.speed) < 1

    companion object {
        const val FOOT = 15f
    }
}

@Composable
fun TabBar(items: List<BarItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val calm = reducedMotion()
    val walker = remember(calm) { Walker(calm) }
    val ribbon = remember { Ribbon() }
    val haptics = rememberHaptics()
    var walking by remember { mutableStateOf(false) }
    LaunchedEffect(selected) { walking = true }
    val frame = rememberTicker(selected, running = walking) {
        walker.step()
        if (walker.resting) walking = false
    }
    Box(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).height(BarRoom),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = 560.dp).padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
            Box(
                Modifier.fillMaxWidth().height(72.dp).footing(30.dp, strength = .05f, drop = 9.dp)
                    .background(Brush.verticalGradient(listOf(Dye.raised, Color(0xFFEFF7F5))), BarShape).border(1.dp, Dye.raised, BarShape),
            )
            Canvas(Modifier.fillMaxWidth().height(72.dp)) {
                frame.longValue
                val d = density
                walker.cell = size.width / d / items.size
                walker.goTo(walker.centerOf(selected))
                val a = walker.a.v
                val b = walker.b.v
                val m = (a + b) / 2
                val span = abs(b - a)
                // As long as ever: stretched it lies flat, together it stands high.
                val high = sqrt(max(24f, 37f * 37f * .80f - (span / 2).pow(2))) * .84f
                ribbon.clear()
                for (i in 0..20) {
                    val q = PI.toFloat() * (1 - i / 20f)
                    ribbon.add((m + cos(q) * span / 2) * d, (21 - sin(q).coerceAtLeast(0f).pow(.75f) * high) * d)
                }
                native { ribbon.draw(this, 7.5f * d, 9f, flat = true) }
                val wide = max(48f, span + 19)
                drawRoundRect(
                    Brush.verticalGradient(listOf(Hue.redHi, Hue.red), 16 * d, 48 * d), Offset((m - wide / 2) * d, 15 * d), Size(wide * d, 33 * d), CornerRadius(12.5f * d),
                )
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = .4f), Color.White.copy(alpha = 0f)), 16 * d, 34 * d),
                    Offset((m - wide / 2 + 1) * d, 16 * d), Size((wide - 2) * d, 31 * d), CornerRadius(12 * d), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * d),
                )
            }
            Row(Modifier.fillMaxWidth().height(72.dp).selectableGroup()) {
                items.forEachIndexed { i, item ->
                    val on = i == selected
                    val source = remember { MutableInteractionSource() }
                    val focused by source.collectIsFocusedAsState()
                    Column(
                        Modifier.weight(1f).height(72.dp).sink(source)
                            .selectable(on, source, null, role = Role.Tab) {
                                haptics.play(Feel.Tick)
                                onSelect(i)
                            }
                            .focusRing(focused, 22.dp),
                        Arrangement.Top, Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 19.dp).size(25.dp)) {
                            // White while the lock is behind it, wherever the lock is on its way.
                            fun Modifier.where(near: Boolean) = graphicsLayer {
                                frame.longValue
                                val center = (walker.a.v + walker.b.v) / 2
                                val share = if (walker.a.v < 0) (if (on) 1f else 0f) else (1 - abs(center - walker.centerOf(i)) / 30).coerceIn(0f, 1f)
                                alpha = if (near) share else 1 - share
                            }
                            Icon(painterResource(item.icon), null, Modifier.size(25.dp).where(false), tint = Dye.ink)
                            Icon(painterResource(item.icon), null, Modifier.size(25.dp).where(true), tint = Color.White)
                        }
                        Text(
                            item.label, Modifier.padding(top = 6.dp), style = SrType.nav.capScale(1.15f), color = if (on) Dye.ink else Dye.inkSoft,
                            maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
