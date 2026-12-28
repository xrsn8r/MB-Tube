package app.materialbox.tube.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import com.materialkolor.hct.Hct
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.staticCompositionLocalOf
import app.materialbox.tube.AppContainer
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import app.materialbox.tube.R
import app.materialbox.tube.data.Look

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }

/**
 * Material 3 Expressive in the colours of the system (the wallpaper on a phone, the accent colour in Windows),
 * with the expressive spring-based motion scheme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TubeTheme(look: Look = Look.SYSTEM, /** Real black behind everything whenever it's dark. */ pureBlack: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (look) { Look.SYSTEM -> isSystemInDarkTheme(); Look.LIGHT -> false; Look.DARK -> true }
    val black = dark && pureBlack
    val colors = systemColors(dark).let { if (black) it.pureBlack() else if (dark) it.standardDark() else it }
    CompositionLocalProvider(LocalDarkTheme provides dark, LocalPureBlack provides black) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            shapes = AppShapes,
            // Text is readable without every screen saying so.
            content = { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content) },
        )
    }
}

/** Whether the app is currently dark. Use this, not isSystemInDarkTheme(). */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** Whether it's dark with a real black background. */
val LocalPureBlack = staticCompositionLocalOf { false }

/** The colour of the glass bars. On black they need a lighter one to stand out. */
@Composable
internal fun glassTint(): Color = MaterialTheme.colorScheme.run { if (LocalPureBlack.current) surfaceContainerHighest else surfaceContainerHigh }

/**
 * AMOLED variant of a dark scheme: true black behind everything, with cards and controls in the same
 * few steps of grey on every screen (the wallpaper's own are too close to black to see).
 */
fun ColorScheme.pureBlack(): ColorScheme {
    val tone = tones()
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = tone(6.0),
        surfaceContainer = tone(8.0),
        surfaceContainerHigh = tone(11.0),
        surfaceContainerHighest = tone(16.0),
        surfaceBright = tone(20.0),
        surfaceVariant = tone(16.0),
        inverseOnSurface = Color.Black,
    )
}

/** Greys with a hint of this scheme's own hue, by lightness (0 to 100). */
private fun ColorScheme.tones(): (Double) -> Color {
    val ref = Hct.fromInt(surfaceContainer.toArgb())
    return { t -> Color(Hct.from(ref.hue, ref.chroma.coerceAtMost(8.0), t).toInt()) }
}

/**
 * The classic Material dark surfaces (background at tone 6, containers stepping up from there),
 * keeping the wallpaper's tint. Recent Pixel builds hand out near-black dynamic dark backgrounds,
 * which made normal dark look identical to Pure black.
 */
fun ColorScheme.standardDark(): ColorScheme {
    val tone = tones()
    return copy(
        background = tone(6.0),
        surface = tone(6.0),
        surfaceDim = tone(6.0),
        surfaceContainerLowest = tone(4.0),
        surfaceContainerLow = tone(10.0),
        surfaceContainer = tone(12.0),
        surfaceContainerHigh = tone(17.0),
        surfaceContainerHighest = tone(22.0),
        surfaceBright = tone(24.0),
    )
}

/**
 * The app's corners (see docs/DESIGN.md): 12 for thumbnails inside a card, 20 for cards and posters,
 * 28 for sheets and dialogs. Buttons, chips and badges are pills (CircleShape).
 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * MB Round everywhere, bold for titles. Small text has digits of one width, so clocks and counts don't jump.
 * The font is made in the MaterialBox repository (scripts/make-font.py).
 */
private val AppTypography: Typography = Typography().let { base ->
    fun TextStyle.round(weight: FontWeight? = null, even: Boolean = false) =
        copy(fontFamily = AppFont, fontWeight = weight ?: fontWeight, letterSpacing = 0.sp, fontFeatureSettings = if (even) "tnum" else null)
    base.copy(
        displayLarge = base.displayLarge.round(FontWeight.Bold),
        displayMedium = base.displayMedium.round(FontWeight.Bold),
        displaySmall = base.displaySmall.round(FontWeight.Bold),
        headlineLarge = base.headlineLarge.round(FontWeight.Bold),
        headlineMedium = base.headlineMedium.round(FontWeight.Bold),
        headlineSmall = base.headlineSmall.round(FontWeight.Bold),
        titleLarge = base.titleLarge.round(FontWeight.Bold),
        titleMedium = base.titleMedium.round(FontWeight.SemiBold),
        titleSmall = base.titleSmall.round(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.round(),
        bodyMedium = base.bodyMedium.round(even = true),
        bodySmall = base.bodySmall.round(even = true),
        labelLarge = base.labelLarge.round(FontWeight.SemiBold, even = true),
        labelMedium = base.labelMedium.round(even = true),
        labelSmall = base.labelSmall.round(even = true),
    )
}

/** The wallpaper's colours. */
@Composable
private fun systemColors(dark: Boolean): ColorScheme = LocalContext.current.let { if (dark) dynamicDarkColorScheme(it) else dynamicLightColorScheme(it) }

/** Our own font: Outfit with rounded corners. */
val AppFont = FontFamily(
    Font(R.font.mb_round_regular, FontWeight.Normal),
    Font(R.font.mb_round_medium, FontWeight.Medium),
    Font(R.font.mb_round_semibold, FontWeight.SemiBold),
    Font(R.font.mb_round_bold, FontWeight.Bold),
)
