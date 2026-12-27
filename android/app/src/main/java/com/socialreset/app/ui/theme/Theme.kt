package com.socialreset.app.ui.theme

import android.animation.ValueAnimator
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.socialreset.app.R

/** Colours with a meaning. Safe for text and controls; the bright scene colours are in [Hue]. */
object Dye {
    val ground = Color(0xFFF6FBFA)
    val raised = Color(0xFFFFFFFF)
    val sunken = Color(0xFFE0EDEB)
    val line = Color(0xFFD3E3E1)
    val outline = Color(0xFF6A898D)
    val ink = Color(0xFF3A0B18)
    val inkSoft = Color(0xFF6F333F)
    /** The user. */
    val madder = Color(0xFFC92A1E)
    val madderDeep = Color(0xFF9E1A14)
    val madderTint = Color(0xFFFFD8CC)
    /** The Keeper. */
    val turmeric = Color(0xFFFFC53D)
    val turmericDeep = Color(0xFF7A4300)
    val turmericTint = Color(0xFFFFEBB8)
    /** Another person. */
    val indigo = Color(0xFF0C5A63)
    val indigoDeep = Color(0xFF083B46)
    val indigoTint = Color(0xFFCDEBE8)
    val leaf = Color(0xFF1F6B3B)
    val leafTint = Color(0xFFD5EECB)
    val rust = Color(0xFF943A00)
    val rustTint = Color(0xFFFFDFC4)
    val onStrong = Color(0xFFFFFCF8)
}

/** Bright colours of the scenes and the crew. Never for text. */
object Hue {
    val aqua = Color(0xFF8FD3D6)
    val aquaHi = Color(0xFFD9F1EE)
    val aquaLo = Color(0xFF6CC0C6)
    val teal = Color(0xFF0C5A63)
    val tealDk = Color(0xFF083B46)
    val night = Color(0xFF05222D)
    val red = Color(0xFFF2452E)
    val redHi = Color(0xFFFF8A62)
    val redLo = Color(0xFFB9182B)
    val gold = Color(0xFFFFC53D)
    val goldHi = Color(0xFFFFE08A)
    val goldLo = Color(0xFFF09A1A)
    val blush = Color(0xFFFFD8CC)
    val cream = Color(0xFFFFF1E2)
    val bandA = Color(0xFF4B0F20)
    val bandB = Color(0xFFFFE3CF)
    /** Dark bands on a dark field. */
    val bandNight = Color(0xFF96233C)
    val pink = Color(0xFFFF8FA3)
}

private val DarkSoft = Color(0xFFD3ECE8)

/** What the current content lies on. Text and quiet controls take their colour from it. */
enum class Field(stops: List<Color>, val color: Color, val dark: Boolean = false) {
    Ground(listOf(Dye.ground, Color(0xFFE8F4F2)), color = Dye.ground),
    Raised(listOf(Dye.raised, Dye.raised), color = Dye.raised),
    Turmeric(listOf(Hue.goldHi, Hue.gold), color = Hue.gold),
    Madder(listOf(Color(0xFFFFE6DD), Dye.madderTint), color = Dye.madderTint),
    Indigo(listOf(Color(0xFFE2F4F2), Dye.indigoTint), color = Dye.indigoTint),
    Day(listOf(Hue.aqua, Color(0xFFBFE7E4), Color(0xFFFFF0CF)), color = Color(0xFFBFE7E4)),
    Night(listOf(Hue.night, Hue.teal), color = Hue.tealDk, dark = true),
    Block(listOf(Color(0xFF0F6974), Hue.tealDk), color = Hue.teal, dark = true),
    Pass(listOf(Hue.goldHi, Hue.gold), color = Hue.gold),
    Hold(listOf(Hue.tealDk, Hue.night), color = Hue.tealDk, dark = true),
    Limits(listOf(Color(0xFFFFD98C), Color(0xFFFFEBC0), Color(0xFFFFF8E6)), color = Color(0xFFFFEBC0)),
    People(listOf(Color(0xFFFFB9A8), Hue.blush, Color(0xFFFFF0E8)), color = Hue.blush),
    ;

    val brush: Brush = Brush.verticalGradient(stops)
    /** The colour at the lower edge, for whatever has to fade out there. */
    val end: Color = stops.last()
    val ink: Color get() = if (dark) Hue.cream else Dye.ink
    val inkSoft: Color get() = if (dark) DarkSoft else if (this == Ground || this == Raised) Dye.inkSoft else Color(0xFF5A2530)
}

val LocalField = compositionLocalOf { Field.Ground }

@OptIn(ExperimentalTextApi::class)
private fun face(file: Int, weight: Int, width: Float? = null) = Font(
    file, FontWeight(weight),
    variationSettings = if (width == null) FontVariation.Settings(FontVariation.weight(weight))
    else FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

private val Display = FontFamily(face(R.font.anybody, 820, 96f), face(R.font.anybody, 900, 100f))
private val Reading = FontFamily(listOf(400, 500, 600, 700, 800).map { face(R.font.gabarito, it) })

object SrType {
    private fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int, tracking: TextUnit = 0.sp) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = (line.toFloat() / size).em,
        letterSpacing = tracking,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    private val Heavy = FontWeight(820)

    val timer = style(Display, FontWeight.Black, 68, 68, (-0.012).em).tnum()
    val display = style(Display, FontWeight.Black, 50, 52, (-0.012).em).tnum()
    val headline = style(Display, Heavy, 30, 35, (-0.012).em).copy(lineBreak = LineBreak.Heading)
    val headlineSmall = style(Display, Heavy, 22, 27, (-0.012).em).copy(lineBreak = LineBreak.Heading)
    val title = style(Reading, FontWeight.Bold, 18, 23)
    val body = style(Reading, FontWeight.Medium, 17, 25)
    val label = style(Reading, FontWeight.ExtraBold, 17, 21)
    val small = style(Reading, FontWeight.SemiBold, 15, 20)
    val nav = style(Reading, FontWeight.Bold, 12, 15)
}

fun TextStyle.tnum(): TextStyle = copy(fontFeatureSettings = "tnum")

/** Large numbers may not grow with the system font as far as reading text does. */
@Composable
fun TextStyle.capScale(max: Float): TextStyle {
    val scale = LocalDensity.current.fontScale
    return if (scale <= max) this else copy(fontSize = fontSize * (max / scale))
}

object Ease {
    val decelerate = CubicBezierEasing(.16f, 1f, .3f, 1f)
    val standard = CubicBezierEasing(.2f, 0f, 0f, 1f)
    val accelerate = CubicBezierEasing(.3f, 0f, .8f, .15f)
}

/** Mass 1. Everything that moves by itself uses one of these. */
object Springs {
    fun <T> press(): SpringSpec<T> = spring(.55f, 520f)
    fun <T> settle(): SpringSpec<T> = spring(.86f, 260f)
    fun <T> bouncy(): SpringSpec<T> = spring(.5f, 240f)
    fun <T> soft(): SpringSpec<T> = spring(.82f, 90f)
}

@Composable
fun reducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember {
        !ValueAnimator.areAnimatorsEnabled() || Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

private val Scheme = lightColorScheme(
    primary = Dye.madder,
    onPrimary = Dye.onStrong,
    primaryContainer = Dye.madderTint,
    onPrimaryContainer = Dye.madderDeep,
    inversePrimary = Dye.madderTint,
    secondary = Dye.turmeric,
    onSecondary = Dye.ink,
    secondaryContainer = Dye.turmericTint,
    onSecondaryContainer = Dye.turmericDeep,
    tertiary = Dye.indigo,
    onTertiary = Dye.onStrong,
    tertiaryContainer = Dye.indigoTint,
    onTertiaryContainer = Dye.indigoDeep,
    background = Dye.ground,
    onBackground = Dye.ink,
    surface = Dye.ground,
    onSurface = Dye.ink,
    surfaceVariant = Dye.sunken,
    onSurfaceVariant = Dye.inkSoft,
    surfaceTint = Dye.raised,
    inverseSurface = Dye.ink,
    inverseOnSurface = Dye.onStrong,
    error = Dye.rust,
    onError = Dye.onStrong,
    errorContainer = Dye.rustTint,
    onErrorContainer = Dye.ink,
    outline = Dye.outline,
    outlineVariant = Dye.line,
    scrim = Dye.ink,
    surfaceBright = Dye.raised,
    surfaceDim = Dye.sunken,
    surfaceContainerLowest = Dye.raised,
    surfaceContainerLow = Dye.raised,
    surfaceContainer = Dye.raised,
    surfaceContainerHigh = Dye.raised,
    surfaceContainerHighest = Dye.sunken,
)

private val Type = Typography(
    displayLarge = SrType.timer,
    displayMedium = SrType.display,
    displaySmall = SrType.display,
    headlineLarge = SrType.headline,
    headlineMedium = SrType.headline,
    headlineSmall = SrType.headlineSmall,
    titleLarge = SrType.headlineSmall,
    titleMedium = SrType.title,
    titleSmall = SrType.label,
    bodyLarge = SrType.body,
    bodyMedium = SrType.body,
    bodySmall = SrType.small,
    labelLarge = SrType.label,
    labelMedium = SrType.small,
    labelSmall = SrType.nav,
)

/** Light only, and no dynamic colour: the colours carry meaning. */
@Composable
fun SocialResetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        typography = Type,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(32.dp),
        ),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Dye.ink,
            LocalTextStyle provides SrType.body,
            LocalTextSelectionColors provides TextSelectionColors(Dye.madder, Dye.turmeric),
            content = content,
        )
    }
}
