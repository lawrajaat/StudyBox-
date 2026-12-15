package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.ThemePreference

@Immutable
data class CupertinoPalette(
    val isDark: Boolean,
    val groupedBackground: Color,
    val cardSurface: Color,
    val secondaryFill: Color,
    val tertiaryFill: Color,
    val separator: Color,
    val labelPrimary: Color,
    val labelSecondary: Color,
    val systemBlue: Color,
    val systemBlueSoft: Color,
    val systemGreen: Color,
    val systemGreenSoft: Color,
    val systemIndigo: Color,
    val systemOrange: Color,
    val systemOrangeSoft: Color,
    val systemRed: Color,
    val systemRedSoft: Color,
    val systemTeal: Color,
    val incomingBubble: Color
)

private val LightCupertinoPalette = CupertinoPalette(
    isDark = false,
    groupedBackground = IosGroupedBgLight,
    cardSurface = IosCardSurfaceLight,
    secondaryFill = IosSecondaryFillLight,
    tertiaryFill = IosTertiaryFillLight,
    separator = IosSeparatorLight,
    labelPrimary = IosLabelPrimaryLight,
    labelSecondary = IosLabelSecondaryLight,
    systemBlue = IosBlueLight,
    systemBlueSoft = IosBlueContainerLight,
    systemGreen = IosGreenLight,
    systemGreenSoft = IosGreenContainerLight,
    systemIndigo = IosIndigoLight,
    systemOrange = IosOrangeLight,
    systemOrangeSoft = IosOrangeContainerLight,
    systemRed = IosRedLight,
    systemRedSoft = IosRedContainerLight,
    systemTeal = IosTealLight,
    incomingBubble = IosSecondaryFillLight
)

private val DarkCupertinoPalette = CupertinoPalette(
    isDark = true,
    groupedBackground = IosGroupedBgDark,
    cardSurface = IosCardSurfaceDark,
    secondaryFill = IosSecondaryFillDark,
    tertiaryFill = IosTertiaryFillDark,
    separator = IosSeparatorDark,
    labelPrimary = IosLabelPrimaryDark,
    labelSecondary = IosLabelSecondaryDark,
    systemBlue = IosBlueDark,
    systemBlueSoft = IosBlueContainerDark,
    systemGreen = IosGreenDark,
    systemGreenSoft = IosGreenContainerDark,
    systemIndigo = IosIndigoDark,
    systemOrange = IosOrangeDark,
    systemOrangeSoft = IosOrangeContainerDark,
    systemRed = IosRedDark,
    systemRedSoft = IosRedContainerDark,
    systemTeal = IosTealDark,
    incomingBubble = IosSecondaryFillDark
)

val LocalCupertinoPalette = staticCompositionLocalOf { LightCupertinoPalette }

val MaterialTheme.cupertino: CupertinoPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalCupertinoPalette.current

private val DarkColors = darkColorScheme(
    primary = IosBlueDark,
    onPrimary = Color.White,
    primaryContainer = IosBlueContainerDark,
    onPrimaryContainer = IosLabelPrimaryDark,
    secondary = IosGreenDark,
    onSecondary = Color.Black,
    secondaryContainer = IosGreenContainerDark,
    onSecondaryContainer = IosLabelPrimaryDark,
    tertiary = IosIndigoDark,
    background = IosGroupedBgDark,
    onBackground = IosLabelPrimaryDark,
    surface = IosCardSurfaceDark,
    onSurface = IosLabelPrimaryDark,
    surfaceVariant = IosSecondaryFillDark,
    onSurfaceVariant = IosLabelSecondaryDark,
    outline = IosSeparatorDark,
    outlineVariant = IosSeparatorDark,
    error = IosRedDark,
    onError = Color.White,
    errorContainer = IosRedContainerDark,
    onErrorContainer = IosLabelPrimaryDark
)

private val LightColors = lightColorScheme(
    primary = IosBlueLight,
    onPrimary = Color.White,
    primaryContainer = IosBlueContainerLight,
    onPrimaryContainer = IosLabelPrimaryLight,
    secondary = IosGreenLight,
    onSecondary = Color.White,
    secondaryContainer = IosGreenContainerLight,
    onSecondaryContainer = IosLabelPrimaryLight,
    tertiary = IosIndigoLight,
    background = IosGroupedBgLight,
    onBackground = IosLabelPrimaryLight,
    surface = IosCardSurfaceLight,
    onSurface = IosLabelPrimaryLight,
    surfaceVariant = IosSecondaryFillLight,
    onSurfaceVariant = IosLabelSecondaryLight,
    outline = IosSeparatorLight,
    outlineVariant = IosSeparatorLight,
    error = IosRedLight,
    onError = Color.White,
    errorContainer = IosRedContainerLight,
    onErrorContainer = IosLabelPrimaryLight
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun AiSuperLearningTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkCupertinoPalette else LightCupertinoPalette
    CompositionLocalProvider(LocalCupertinoPalette provides palette) {
        MaterialTheme(
            colorScheme = if (useDark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
