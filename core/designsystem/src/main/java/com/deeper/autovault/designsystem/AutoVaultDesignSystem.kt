package com.deeper.autovault.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Brand colors retain the palette already used by the application. */
object VaultColors {
    val Teal = Color(0xFF0F5C5E)
    val TealDark = Color(0xFF003738)
    val TealLight = Color(0xFF83D4D1)
    val Brass = Color(0xFF7A5900)
    val BrassDark = Color(0xFF402D00)
    val BrassLight = Color(0xFFF2B84B)
    val LightBackground = Color(0xFFF4F7F6)
    val DarkBackground = Color(0xFF0E1514)
}

/** Shared spacing scale for consistent feature layouts. */
object VaultSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val section = 40.dp
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF0F5C5E), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBE7), onPrimaryContainer = Color(0xFF052F30),
    secondary = Color(0xFF4A6362), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8E6), onSecondaryContainer = Color(0xFF0C1F1F),
    tertiary = Color(0xFF7A5900), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE3A8), onTertiaryContainer = Color(0xFF261A00),
    background = Color(0xFFF4F7F6), onBackground = Color(0xFF161D1C),
    surface = Color(0xFFF4F7F6), onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFDCE5E3), onSurfaceVariant = Color(0xFF404948),
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEAF0EF),
    surfaceContainerHigh = Color(0xFFE3EBE9), surfaceContainerHighest = Color(0xFFDDE5E3),
    outline = Color(0xFF707978), outlineVariant = Color(0xFFC0C9C7),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF83D4D1), onPrimary = Color(0xFF003738),
    primaryContainer = Color(0xFF0F4546), onPrimaryContainer = Color(0xFFB6EDEA),
    secondary = Color(0xFFB1CCCA), onSecondary = Color(0xFF1C3534),
    secondaryContainer = Color(0xFF2A3F3E), onSecondaryContainer = Color(0xFFCDE8E6),
    tertiary = Color(0xFFF2B84B), onTertiary = Color(0xFF402D00),
    tertiaryContainer = Color(0xFF5B4300), onTertiaryContainer = Color(0xFFFFE3A8),
    background = Color(0xFF0E1514), onBackground = Color(0xFFDEE4E2),
    surface = Color(0xFF0E1514), onSurface = Color(0xFFDEE4E2),
    surfaceVariant = Color(0xFF3F4948), onSurfaceVariant = Color(0xFFBEC9C7),
    surfaceContainerLow = Color(0xFF161D1C), surfaceContainer = Color(0xFF1A2120),
    surfaceContainerHigh = Color(0xFF252C2B), surfaceContainerHighest = Color(0xFF2F3635),
    outline = Color(0xFF899391), outlineVariant = Color(0xFF3F4948),
)

private val VaultTypography = Typography()

@Composable
fun AutoVaultDesignTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = VaultTypography,
        content = content,
    )
}
