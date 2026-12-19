package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LiveTvDarkColorScheme = darkColorScheme(
    primary = BroadcastCyan,
    onPrimary = TextOnAccent,
    primaryContainer = BroadcastCyanContainer,
    onPrimaryContainer = BroadcastCyan,
    secondary = VerifiedEmerald,
    onSecondary = TextOnAccent,
    secondaryContainer = VerifiedEmeraldContainer,
    onSecondaryContainer = VerifiedEmerald,
    tertiary = ReviewAmber,
    onTertiary = TextOnAccent,
    tertiaryContainer = ReviewAmberContainer,
    onTertiaryContainer = ReviewAmber,
    error = ErrorRose,
    onError = TextOnAccent,
    errorContainer = ErrorRoseContainer,
    onErrorContainer = ErrorRose,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = CharcoalSurface,
    onSurface = TextPrimary,
    surfaceVariant = CharcoalSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalSurfaceVariant,
    surfaceContainerHigh = ElevatedSurface,
    surfaceContainerHighest = ElevatedSurfaceFocused,
    outline = SubtleBorder,
    outlineVariant = CharcoalSurfaceVariant
)

val LiveTvShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LiveTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LiveTvDarkColorScheme,
        typography = AppTypography,
        shapes = LiveTvShapes,
        content = content
    )
}
