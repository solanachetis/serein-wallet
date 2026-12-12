package app.serein.wallet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.serein.wallet.R

/**
 * Colors the Material roles do not cover.
 * [accent] is the one yellow: the main action, the active tab and the thing to do today.
 * [accentText] is that yellow when it has to be read as text on the ground.
 */
@Immutable
data class Extra(
    val positive: Color,
    val negative: Color,
    val warn: Color,
    val card: Color,
    val cardHigh: Color,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val line: Color,
    val bar: Color,
)

val LocalExtra = staticCompositionLocalOf { DarkExtra }

private val Jaune = Color(0xFFFFD600)
private val Noir = Color(0xFF16191C)

private val DarkColors = darkColorScheme(
    primary = Jaune,
    onPrimary = Noir,
    primaryContainer = Jaune,
    onPrimaryContainer = Noir,
    secondaryContainer = Jaune,
    onSecondaryContainer = Noir,
    background = Noir,
    onBackground = Color.White,
    surface = Noir,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF24292D),
    onSurfaceVariant = Color(0xFFA9B1B8),
    surfaceContainerLowest = Noir,
    surfaceContainerLow = Color(0xFF1C2023),
    surfaceContainer = Color(0xFF1C2023),
    surfaceContainerHigh = Color(0xFF24292D),
    surfaceContainerHighest = Color(0xFF30363B),
    outline = Color(0xFF4A535B),
    outlineVariant = Color(0xFF30363B),
    error = Color(0xFFFF6B5E),
    onError = Noir,
)
private val DarkExtra = Extra(
    positive = Color(0xFF3DDC84),
    negative = Color(0xFFFF6B5E),
    warn = Color(0xFFFF9A3C),
    card = Color(0xFF24292D),
    cardHigh = Color(0xFF30363B),
    accent = Jaune,
    onAccent = Noir,
    accentText = Jaune,
    line = Color(0xFF30363B),
    bar = Color(0xFF101315),
)

// Light: yellow on white cannot be read as text, so Material's own text buttons and links use black;
// the yellow stays on filled shapes (main button, active tab, the tile to do).
private val LightColors = lightColorScheme(
    primary = Noir,
    onPrimary = Color.White,
    primaryContainer = Jaune,
    onPrimaryContainer = Noir,
    secondaryContainer = Jaune,
    onSecondaryContainer = Noir,
    background = Color(0xFFF3F4F5),
    onBackground = Noir,
    surface = Color(0xFFF3F4F5),
    onSurface = Noir,
    surfaceVariant = Color.White,
    onSurfaceVariant = Color(0xFF4F575E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE7E9EB),
    surfaceContainerHighest = Color(0xFFDADDE0),
    outline = Color(0xFF8A9299),
    outlineVariant = Color(0xFFDADDE0),
    error = Color(0xFFC62828),
    onError = Color.White,
)
private val LightExtra = Extra(
    positive = Color(0xFF16803C),
    negative = Color(0xFFC62828),
    warn = Color(0xFFB45309),
    card = Color.White,
    cardHigh = Color(0xFFE7E9EB),
    accent = Jaune,
    onAccent = Noir,
    accentText = Color(0xFF7A5C00),
    line = Color(0xFFDADDE0),
    bar = Color.White,
)

/** Big slanted capitals for figures, titles and buttons: the voice of the theme. */
val Display = FontFamily(
    Font(R.font.barlow_condensed_bold_italic, FontWeight.Bold, FontStyle.Italic),
    Font(R.font.barlow_condensed_extrabold_italic, FontWeight.ExtraBold, FontStyle.Italic),
    Font(R.font.barlow_condensed_black_italic, FontWeight.Black, FontStyle.Italic),
)

/** Running text: wide and easy to read at night. */
val Body = FontFamily(
    Font(R.font.montserrat_regular, FontWeight.Normal),
    Font(R.font.montserrat_medium, FontWeight.Medium),
    Font(R.font.montserrat_semibold, FontWeight.SemiBold),
    Font(R.font.montserrat_bold, FontWeight.Bold),
)

private fun display(size: Int, line: Int, w: FontWeight = FontWeight.Black) =
    TextStyle(fontFamily = Display, fontStyle = FontStyle.Italic, fontWeight = w, fontSize = size.sp, lineHeight = line.sp)

private fun body(size: Int, line: Int, w: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Body, fontWeight = w, fontSize = size.sp, lineHeight = line.sp)

private val Type = Typography(
    displayLarge = display(80, 80),
    displayMedium = display(46, 48),
    displaySmall = display(36, 40),
    headlineLarge = display(34, 38),
    headlineMedium = display(32, 36),
    headlineSmall = display(30, 34),
    titleLarge = display(24, 28, FontWeight.ExtraBold),
    titleMedium = body(17, 23, FontWeight.SemiBold),
    titleSmall = body(15, 20, FontWeight.SemiBold),
    bodyLarge = body(17, 24),
    bodyMedium = body(15, 21),
    bodySmall = body(14, 19),
    labelLarge = display(22, 26, FontWeight.ExtraBold),
    labelMedium = body(13, 17, FontWeight.SemiBold),
    labelSmall = body(12, 16, FontWeight.SemiBold).copy(letterSpacing = 0.06.em),
)

@Composable
fun SereinTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalExtra provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = Type, content = content)
    }
}
