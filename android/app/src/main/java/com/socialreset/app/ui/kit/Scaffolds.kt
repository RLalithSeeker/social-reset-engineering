package com.socialreset.app.ui.kit

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.crew.SceneKind
import com.socialreset.app.ui.crew.Weather
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType

/** Reading width on tablets and in landscape. */
private val MaxContent = 600.dp

@Composable
fun TabScreen(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    dock: (@Composable ColumnScope.() -> Unit)? = null,
    field: Field = Field.Ground,
    hero: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Frame(modifier, field, dock, true, hero, content) {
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
    hero: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Frame(modifier, field, dock, scroll, hero, content) {
    if (header != null) {
        header()
    } else if (title != null || onBack != null) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp)
                .padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            if (onBack != null) SrIconButton(R.drawable.ic_back, stringResource(R.string.a_back), onBack)
            Text(title.orEmpty(), Modifier.weight(1f).semantics { heading() }, color = LocalField.current.ink, style = SrType.headlineSmall)
            actions()
        }
    }
}

/** Room at the lower end that the tab bar covers. Zero where there is none. */
internal val LocalBarRoom = compositionLocalOf { 0.dp }

private val SheetShape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)

/** The weather that belongs to a field, if it has any. */
private val Field.scene: SceneKind?
    get() = when (this) {
        Field.Day -> SceneKind.Day
        Field.Night -> SceneKind.Night
        Field.Limits -> SceneKind.Limits
        Field.People -> SceneKind.People
        Field.Block -> SceneKind.Block
        Field.Hold -> SceneKind.Hold
        Field.Pass -> SceneKind.Pass
        else -> null
    }

/** As high as [height] says, read while laying out, so a page that grows takes its field along. */
private fun Modifier.asHighAs(height: Density.() -> Int): Modifier = layout { measurable, constraints ->
    val high = height().coerceAtLeast(0)
    val placed = measurable.measure(constraints.copy(minHeight = high, maxHeight = high))
    layout(placed.width, high) { placed.place(0, 0) }
}

/** Before the first measuring there is no height yet; most heroes are about this high. */
private val HeroGuess = 480.dp

@Composable
private fun Frame(
    modifier: Modifier,
    field: Field,
    dock: (@Composable ColumnScope.() -> Unit)?,
    scroll: Boolean,
    hero: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
    top: @Composable () -> Unit,
) = CompositionLocalProvider(LocalField provides field) {
    val bar = LocalBarRoom.current
    val state = rememberScrollState()
    val insets = WindowInsets.safeDrawing
    val navigation = WindowInsets.navigationBars.exclude(WindowInsets.ime)
    val density = LocalDensity.current
    var headHeight by remember { mutableIntStateOf(0) }
    var heroHeight by remember { mutableIntStateOf(0) }
    // The sheet has reached the title: from here on the title lies on paper too.
    val docked by remember(density) { derivedStateOf { heroHeight > 0 && state.value > heroHeight - with(density) { 6.dp.toPx() } } }
    val onPaper = hero != null && docked
    val paper by animateFloatAsState(if (onPaper) 1f else 0f, tween(180), label = "paper")
    val end = if (hero != null) Dye.ground else field.end
    BarIcons(field.dark && !onPaper)
    Box(modifier.fillMaxSize().then(if (hero != null) Modifier.background(Dye.ground) else Modifier.background(field.brush))) {
        Crossfade(
            field,
            if (hero != null) {
                // Ends behind the sheet, however high the hero is.
                Modifier.fillMaxWidth()
                    .asHighAs { insets.getTop(this) + headHeight + (if (heroHeight > 0) heroHeight else HeroGuess.roundToPx()) + 72.dp.roundToPx() }
                    .graphicsLayer { translationY = -state.value * .45f }
            } else Modifier.fillMaxSize(),
            tween(320), label = "field",
        ) { shown ->
            val kind = shown.scene
            if (kind != null) Weather(kind, Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize().background(shown.brush))
        }
        if (hero != null) {
            Box(Modifier.fillMaxWidth().asHighAs { insets.getTop(this) + headHeight }.graphicsLayer { alpha = paper }.background(Dye.ground))
        }
        Column(
            Modifier.fillMaxSize().imePadding().windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CompositionLocalProvider(LocalField provides if (onPaper) Field.Ground else field) {
                Box(Modifier.widthIn(max = MaxContent).onSizeChanged { headHeight = it.height }) { top() }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val room = maxHeight
                val below = if (dock != null) Modifier.padding(bottom = if (scroll || hero != null) 32.dp else 0.dp)
                else Modifier.navigationBarsPadding().padding(bottom = bar + if (scroll) 28.dp else 0.dp)
                val inner = Modifier.widthIn(max = MaxContent).fillMaxWidth().padding(horizontal = 20.dp).then(below)
                if (hero != null) {
                    Column(Modifier.fillMaxWidth().verticalScroll(state), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(
                            Modifier.onSizeChanged { heroHeight = it.height }.widthIn(max = MaxContent).fillMaxWidth().padding(horizontal = 20.dp),
                            content = hero,
                        )
                        CompositionLocalProvider(LocalField provides Field.Ground) {
                            Box(
                                Modifier.fillMaxWidth().heightIn(min = room * .6f).footing(34.dp, strength = .025f, drop = (-8).dp).background(Dye.ground, SheetShape)
                                    .padding(top = 20.dp),
                                contentAlignment = Alignment.TopCenter,
                            ) { Column(inner, content = content) }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(12.dp).graphicsLayer { alpha = paper }.background(FadeDown))
                } else if (scroll) {
                    Column(Modifier.fillMaxWidth().verticalScroll(state), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.heightIn(min = room).then(inner), content = content)
                    }
                } else {
                    Column(Modifier.fillMaxHeight().then(inner), content = content)
                }
                // What scrolls goes out in front of the buttons and the tab bar, never behind them.
                val fade = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                if (dock != null) Box(fade.height(28.dp).background(Brush.verticalGradient(listOf(end.copy(alpha = 0f), end))))
                else if (scroll) {
                    Box(
                        fade.asHighAs { navigation.getBottom(this) + (bar + 20.dp).roundToPx() }
                            .background(Brush.verticalGradient(0f to end.copy(alpha = 0f), .34f to end.copy(alpha = .94f), .5f to end)),
                    )
                }
            }
            if (dock != null) CompositionLocalProvider(LocalField provides if (hero != null) Field.Ground else field) {
                Box(Modifier.fillMaxWidth().background(end), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = MaxContent).fillMaxWidth().navigationBarsPadding()
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp + bar),
                        content = dock,
                    )
                }
            }
        }
    }
}

private val FadeDown = Brush.verticalGradient(listOf(Dye.ground, Dye.ground.copy(alpha = 0f)))
