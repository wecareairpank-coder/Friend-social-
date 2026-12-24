package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AdClipDarkColorScheme = darkColorScheme(
    primary = CoralFlame,
    onPrimary = StudioObsidian,
    primaryContainer = RosePulse.copy(alpha = 0.22f),
    onPrimaryContainer = TextPrimary,
    secondary = ElectricCyan,
    onSecondary = StudioObsidian,
    secondaryContainer = ElectricCyan.copy(alpha = 0.16f),
    onSecondaryContainer = TextPrimary,
    tertiary = AmberGold,
    onTertiary = StudioObsidian,
    background = StudioObsidian,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHighest,
    surfaceContainerHighest = StudioSurfaceHighest,
    outline = StudioOutline,
    outlineVariant = StudioOutline.copy(alpha = 0.5f),
    error = CrimsonError,
    onError = StudioObsidian
)

private val AdClipShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AdClipStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AdClipDarkColorScheme,
        typography = AdClipTypography,
        shapes = AdClipShapes,
        content = content
    )
}
