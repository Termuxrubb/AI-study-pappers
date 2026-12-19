package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorOverlaySubtle = NavyOutline.copy(alpha = 0.45f)

private val FutureDropColorScheme = darkColorScheme(
    primary = MetallicGold,
    onPrimary = MidnightNavy,
    primaryContainer = SoftGoldWash,
    onPrimaryContainer = BrightGold,
    secondary = ElevatedNavy,
    onSecondary = IvoryWhite,
    secondaryContainer = RoyalNavy,
    onSecondaryContainer = BrightGold,
    tertiary = EmeraldSuccess,
    onTertiary = MidnightNavy,
    background = DeepNavy,
    onBackground = IvoryWhite,
    surface = RoyalNavy,
    onSurface = IvoryWhite,
    surfaceVariant = ElevatedNavy,
    onSurfaceVariant = SlateBlueText,
    outline = NavyOutline,
    outlineVariant = ColorOverlaySubtle,
    error = CrimsonAlert,
    onError = IvoryWhite,
    errorContainer = CrimsonContainer,
    onErrorContainer = IvoryWhite
)

val FutureDropShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FutureDropTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FutureDropColorScheme,
        typography = AppTypography,
        shapes = FutureDropShapes,
        content = content
    )
}
