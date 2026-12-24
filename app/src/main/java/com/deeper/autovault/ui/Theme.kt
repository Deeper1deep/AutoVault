package com.deeper.autovault.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours the Material scheme has no role for. */
@Immutable
data class ExtraColors(
    val accent: Color,
    val textMuted: Color,
    val border: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
)

private fun Palette.extra() = ExtraColors(
    accent = Color(accent),
    textMuted = Color(textMuted),
    border = Color(border),
    success = Color(success),
    successContainer = Color(successContainer),
    warning = Color(warning),
    warningContainer = Color(warningContainer),
)

private fun Palette.scheme(base: ColorScheme) = base.copy(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer),
    onPrimaryContainer = Color(onPrimaryContainer),
    secondary = Color(secondary),
    onSecondary = Color(onSecondary),
    secondaryContainer = Color(primaryContainer),
    onSecondaryContainer = Color(onPrimaryContainer),
    tertiary = Color(accent),
    onTertiary = Color(onSecondary),
    tertiaryContainer = Color(warningContainer),
    onTertiaryContainer = Color(textPrimary),
    background = Color(background),
    onBackground = Color(textPrimary),
    surface = Color(background),
    onSurface = Color(textPrimary),
    surfaceVariant = Color(surfaceSubtle),
    onSurfaceVariant = Color(textSecondary),
    surfaceTint = Color(primary),
    surfaceBright = Color(surfaceElevated),
    surfaceDim = Color(background),
    surfaceContainerLowest = Color(surface),
    surfaceContainerLow = Color(surface),
    surfaceContainer = Color(surface),
    surfaceContainerHigh = Color(surfaceElevated),
    surfaceContainerHighest = Color(surfaceSubtle),
    outline = Color(textMuted),
    outlineVariant = Color(border),
    error = Color(error),
    onError = Color(onError),
    errorContainer = Color(errorContainer),
    onErrorContainer = Color(textPrimary),
)

/** The spacing scale; screens use these instead of loose numbers. */
object Spacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 40.dp
    val section = 28.dp
    val screen = 20.dp
    val screenCompact = 16.dp
    val touch = 48.dp
}

object Radius {
    val small = RoundedCornerShape(10.dp)
    val medium = RoundedCornerShape(14.dp)
    val large = RoundedCornerShape(18.dp)
    val extraLarge = RoundedCornerShape(24.dp)
    val dialog = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(100.dp)
}

private val AutoVaultShapes = Shapes(
    extraSmall = Radius.small,
    small = Radius.small,
    medium = Radius.medium,
    large = Radius.large,
    // Material dialogs take this one.
    extraLarge = Radius.dialog,
)

/**
 * The system font, which covers Arabic and Latin. No letter spacing, which would break
 * Arabic joining, line heights with room for marks, and digits of equal width.
 */
private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum",
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private val AutoVaultTypography = Typography(
    displayLarge = style(32, 44, FontWeight.Bold),
    displayMedium = style(30, 42, FontWeight.Bold),
    displaySmall = style(28, 40, FontWeight.Bold),
    headlineLarge = style(28, 40, FontWeight.Bold),
    headlineMedium = style(24, 34, FontWeight.SemiBold),
    headlineSmall = style(22, 32, FontWeight.SemiBold),
    titleLarge = style(20, 30, FontWeight.SemiBold),
    titleMedium = style(16, 25, FontWeight.SemiBold),
    titleSmall = style(14, 22, FontWeight.SemiBold),
    bodyLarge = style(16, 26),
    bodyMedium = style(14, 23),
    bodySmall = style(12, 20),
    labelLarge = style(14, 20, FontWeight.SemiBold),
    labelMedium = style(12, 18, FontWeight.Medium),
    labelSmall = style(11, 16, FontWeight.Medium),
)

private val LocalExtraColors = staticCompositionLocalOf { DarkPalette.extra() }

object AutoVaultTheme {
    val colors: ExtraColors
        @Composable @ReadOnlyComposable
        get() = LocalExtraColors.current
}

@Composable
fun AutoVaultTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    val scheme = palette.scheme(if (dark) darkColorScheme() else lightColorScheme())
    CompositionLocalProvider(LocalExtraColors provides palette.extra()) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AutoVaultTypography,
            shapes = AutoVaultShapes,
            content = content,
        )
    }
}
