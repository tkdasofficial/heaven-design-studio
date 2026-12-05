package com.heaven.design.studio.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.heaven.design.studio.android.domain.model.DensityMode
import com.heaven.design.studio.android.domain.model.ThemeMode

data class StudioMetrics(
    val density: DensityMode = DensityMode.COMFORTABLE,
    val largerTouchTargets: Boolean = false,
    val reducedMotion: Boolean = false,
    val highContrast: Boolean = false,
    val alwaysShowIconLabels: Boolean = false,
    val minTouchTarget: Dp = 48.dp,
    val panelPadding: Dp = 8.dp,
    val itemSpacing: Dp = 6.dp
)

val LocalStudioMetrics = staticCompositionLocalOf { StudioMetrics() }

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioPureWhite,
    onPrimary = StudioSelectedOnWhite,
    primaryContainer = StudioPureWhite,
    onPrimaryContainer = StudioSelectedOnWhite,
    secondary = StudioButtonIdleLabel,
    onSecondary = StudioSelectedOnWhite,
    secondaryContainer = StudioSelectedTintFill,
    onSecondaryContainer = StudioTextPrimary,
    tertiary = StudioPureWhite,
    onTertiary = StudioSelectedOnWhite,
    background = StudioWorkspaceBackdrop,
    onBackground = StudioTextPrimary,
    surface = StudioPanelCharcoal,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioButtonIdleFill,
    onSurfaceVariant = StudioTextSecondaryBalanced,
    surfaceContainerLowest = StudioViewportBg,
    surfaceContainerLow = StudioPanelCharcoal,
    surfaceContainer = StudioButtonIdleFill,
    surfaceContainerHigh = StudioButtonHoverFill,
    outline = StudioButtonHoverBorder,
    outlineVariant = StudioHairlineBorder,
    error = StudioDanger,
    onError = StudioPureWhite
)

private val StudioHighContrastDarkColorScheme = StudioDarkColorScheme.copy(
    background = StudioPureBlack,
    surface = StudioPureBlack,
    surfaceVariant = StudioSurfaceNearBlack,
    surfaceContainer = StudioSurfaceNearBlack,
    surfaceContainerHigh = StudioSurfacePanelDark,
    onBackground = StudioPureWhite,
    onSurface = StudioPureWhite,
    onSurfaceVariant = Color(0xFFD4D4D4),
    outline = StudioPureWhite,
    outlineVariant = Color(0xFF525252),
    primary = StudioPureWhite,
    onPrimary = StudioPureBlack
)

private val StudioLightColorScheme = lightColorScheme(
    primary = StudioPureBlack,
    onPrimary = StudioPureWhite,
    primaryContainer = StudioPureBlack,
    onPrimaryContainer = StudioPureWhite,
    secondary = Color(0xFF333333),
    onSecondary = StudioPureWhite,
    secondaryContainer = StudioSurfaceHighLight,
    onSecondaryContainer = StudioPureBlack,
    tertiary = Color(0xFF1F1F1F),
    onTertiary = StudioPureWhite,
    background = StudioBgLight,
    onBackground = StudioTextPrimaryLight,
    surface = StudioSurfaceLight,
    onSurface = StudioTextPrimaryLight,
    surfaceVariant = StudioSurfaceElevatedLight,
    onSurfaceVariant = StudioTextSecondaryLight,
    surfaceContainerLowest = StudioSurfaceLight,
    surfaceContainerLow = StudioBgLight,
    surfaceContainer = StudioSurfaceElevatedLight,
    surfaceContainerHigh = StudioSurfaceHighLight,
    outline = Color(0xFF444444),
    outlineVariant = StudioBorderLight,
    error = StudioDanger,
    onError = StudioPureWhite
)

private val StudioHighContrastLightColorScheme = StudioLightColorScheme.copy(
    background = Color.White,
    surface = Color.White,
    onBackground = Color.Black,
    onSurface = Color.Black,
    onSurfaceVariant = Color(0xFF262626),
    outline = Color.Black
)

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp)
)

@Composable
fun HeavenStudioTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    uiScale: Float = 1.0f,
    densityMode: DensityMode = DensityMode.COMFORTABLE,
    largerTouchTargets: Boolean = false,
    reducedMotion: Boolean = false,
    highContrast: Boolean = false,
    alwaysShowIconLabels: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = when {
        isDark && highContrast -> StudioHighContrastDarkColorScheme
        isDark -> StudioDarkColorScheme
        highContrast -> StudioHighContrastLightColorScheme
        else -> StudioLightColorScheme
    }
    val metrics = StudioMetrics(
        density = densityMode,
        largerTouchTargets = largerTouchTargets,
        reducedMotion = reducedMotion,
        highContrast = highContrast,
        alwaysShowIconLabels = alwaysShowIconLabels,
        minTouchTarget = if (largerTouchTargets) 52.dp else 44.dp,
        panelPadding = if (densityMode == DensityMode.COMPACT) 6.dp else 8.dp,
        itemSpacing = if (densityMode == DensityMode.COMPACT) 4.dp else 6.dp
    )
    CompositionLocalProvider(LocalStudioMetrics provides metrics) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildStudioTypography(uiScale),
            shapes = StudioShapes,
            content = content
        )
    }
}
