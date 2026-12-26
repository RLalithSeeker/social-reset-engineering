package com.socialreset.app.ui.theme

import android.animation.ValueAnimator
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.socialreset.app.R

/** The dyes. Madder is the user, turmeric the Keeper, indigo another person. Values: tokens.json. */
object Dye {
    val ground = Color(0xFFF7E6DB)
    val raised = Color(0xFFFDF4EC)
    val sunken = Color(0xFFEBD3C5)
    val line = Color(0xFFDDBFAE)
    val outline = Color(0xFF93705F)
    val ink = Color(0xFF2B1720)
    val inkSoft = Color(0xFF6B4A50)
    val madder = Color(0xFFB4234A)
    val madderDeep = Color(0xFF8E1638)
    val madderTint = Color(0xFFF6C9C6)
    val turmeric = Color(0xFFF2B134)
    val turmericDeep = Color(0xFF7A4A00)
    val turmericTint = Color(0xFFFBE0A6)
    val indigo = Color(0xFF2F3F8F)
    val indigoDeep = Color(0xFF22306F)
    val indigoTint = Color(0xFFCFD7F2)
    val leaf = Color(0xFF23633F)
    val leafTint = Color(0xFFCFE3C6)
    val rust = Color(0xFF96330B)
    val rustTint = Color(0xFFF9D3BC)
    val onStrong = Color(0xFFFFF6EE)
}

/** What the current content lies on. Halos and quiet controls take their colour from it. */
enum class Field(val color: Color) {
    Ground(Dye.ground),
    Raised(Dye.raised),
    Turmeric(Dye.turmeric),
    Madder(Dye.madderTint),
    Indigo(Dye.indigoTint),
}

val LocalField = compositionLocalOf { Field.Ground }

private val Wide = FontFamily(
    Font(R.font.anek_latin_wide_bold, FontWeight.Bold),
    Font(R.font.anek_latin_wide_extrabold, FontWeight.ExtraBold),
)
private val Anek = FontFamily(
    Font(R.font.anek_latin_regular, FontWeight.Normal),
    Font(R.font.anek_latin_medium, FontWeight.Medium),
    Font(R.font.anek_latin_semibold, FontWeight.SemiBold),
    Font(R.font.anek_latin_bold, FontWeight.Bold),
)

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

    val timer = style(Wide, FontWeight.ExtraBold, 68, 68, (-0.02).em).tnum()
    val display = style(Wide, FontWeight.ExtraBold, 50, 52, (-0.02).em).tnum()
    val headline = style(Wide, FontWeight.Bold, 29, 34, (-0.01).em).copy(lineBreak = LineBreak.Heading)
    val headlineSmall = style(Wide, FontWeight.Bold, 21, 27).copy(lineBreak = LineBreak.Heading)
    val title = style(Anek, FontWeight.SemiBold, 18, 24)
    val body = style(Anek, FontWeight.Normal, 17, 25)
    val label = style(Anek, FontWeight.SemiBold, 16, 20)
    val small = style(Anek, FontWeight.Medium, 15, 20)
    val nav = style(Anek, FontWeight.SemiBold, 13, 16)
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

/** Light only, and no dynamic colour: the dyes carry meaning. */
@Composable
fun SocialResetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        typography = Type,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(28.dp),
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
