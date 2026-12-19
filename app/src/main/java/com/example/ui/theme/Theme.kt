package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FriendSocialDarkColorScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = ObsidianBg,
    primaryContainer = Color(0xFF33290E),
    onPrimaryContainer = ChampagneGoldLight,
    secondary = SapphireAccent,
    onSecondary = Color.White,
    secondaryContainer = SapphireContainer,
    onSecondaryContainer = Color(0xFFCFE1FF),
    tertiary = AmethystGlow,
    onTertiary = Color.White,
    background = ObsidianBg,
    onBackground = IvoryText,
    surface = ObsidianSurface,
    onSurface = IvoryText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = MutedSlateText,
    outline = ObsidianBorder,
    error = CrimsonAlert,
    onError = Color.White
)

private val FriendSocialLightColorScheme = lightColorScheme(
    primary = AntiqueGold,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF6EBCB),
    onPrimaryContainer = Color(0xFF3E2F04),
    secondary = DeepSapphire,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE7FF),
    onSecondaryContainer = Color(0xFF0A2463),
    tertiary = AmethystGlow,
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = CharcoalText,
    surface = AlabasterSurface,
    onSurface = CharcoalText,
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = CharcoalMuted,
    outline = AlabasterBorder,
    error = Color(0xFFDC2626),
    onError = Color.White
)

val FriendSocialShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FriendSocialTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FriendSocialDarkColorScheme else FriendSocialLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = FriendSocialShapes,
        content = content
    )
}
