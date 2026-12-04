package com.watcherval.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme

/**
 * Semantic ring and ambient colors for Watcherval.
 *
 * Ring colors follow the active Wear OS MaterialTheme colorScheme (system dynamic palette
 * when available, or [FallbackColorScheme] otherwise):
 * - Set 1: primary
 * - Set 2: tertiary (maximum hue contrast against primary)
 * - Outer ring: secondary
 */
object WatchervalColors {
    val set1Ring: Color
        @Composable get() = MaterialTheme.colorScheme.primary

    val set2Ring: Color
        @Composable get() = MaterialTheme.colorScheme.tertiary

    val outerRing: Color
        @Composable get() = MaterialTheme.colorScheme.secondary

    val AmbientStrokeActive = Color(0xFF8A8A8A)
    val AmbientStrokeSecondary = Color(0xFF5E5E5E)
    val AmbientStrokeTrack = Color(0xFF262626)
    val AmbientText = Color(0xFFB8B8B8)
}

private val FallbackColorScheme = ColorScheme(
    primary = Color(0xFFFF7043),
    onPrimary = Color(0xFF2F0D00),
    primaryContainer = Color(0xFF5D210B),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFF4FC3F7),
    onSecondary = Color(0xFF00202D),
    secondaryContainer = Color(0xFF004D67),
    onSecondaryContainer = Color(0xFFC8EFFF),
    tertiary = Color(0xFF26E6A4),
    onTertiary = Color(0xFF00281B),
    tertiaryContainer = Color(0xFF004A34),
    onTertiaryContainer = Color(0xFFB8FCE0),
    background = Color.Black,
    onBackground = Color.White,
    surfaceContainerLow = Color(0xFF14171A),
    surfaceContainer = Color(0xFF1C2024),
    surfaceContainerHigh = Color(0xFF252A2F),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFAEB6BE),
    outline = Color(0xFF444B52),
    outlineVariant = Color(0xFF2C3136),
)

@Composable
fun WatchervalTheme(content: @Composable () -> Unit) {
    val colorScheme = dynamicColorScheme(LocalContext.current) ?: FallbackColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
