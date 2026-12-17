package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val AnitaDarkColorScheme = darkColorScheme(
    primary = DarkPeachPrimary,
    onPrimary = Color(0xFF561D0F),
    primaryContainer = DarkTerracottaContainer,
    onPrimaryContainer = DarkOnTerracottaContainer,
    secondary = DarkSageSecondary,
    onSecondary = Color(0xFF0E381D),
    secondaryContainer = DarkSageContainer,
    onSecondaryContainer = DarkOnSageContainer,
    tertiary = DarkAmberTertiary,
    onTertiary = Color(0xFF472A00),
    tertiaryContainer = DarkAmberContainer,
    onTertiaryContainer = DarkOnAmberContainer,
    background = DarkCocoaBackground,
    onBackground = SoftCreamText,
    surface = DarkCocoaSurface,
    onSurface = SoftCreamText,
    surfaceVariant = DarkCocoaSurfaceHigh,
    onSurfaceVariant = MutedSandText,
    surfaceContainerLow = DarkCocoaSurfaceContainer,
    surfaceContainer = DarkCocoaSurfaceContainer,
    surfaceContainerHigh = DarkCocoaSurfaceHigh,
    outline = Color(0xFF8C776C),
    outlineVariant = Color(0xFF493931),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val AnitaLightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = OnTerracottaContainer,
    secondary = SageSecondary,
    onSecondary = Color.White,
    secondaryContainer = SageContainer,
    onSecondaryContainer = OnSageContainer,
    tertiary = AmberTertiary,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    background = WarmCreamBackground,
    onBackground = DeepEspresso,
    surface = WarmSurface,
    onSurface = DeepEspresso,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = MutedCocoa,
    surfaceContainerLow = WarmSurfaceContainerLow,
    surfaceContainer = WarmSurfaceContainer,
    surfaceContainerHigh = WarmSurfaceContainerHigh,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val AnitaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AnitaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AnitaDarkColorScheme else AnitaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AnitaTypography,
        shapes = AnitaShapes,
        content = content
    )
}
