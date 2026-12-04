package com.example.ui.theme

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

@Immutable
data class KhataSemanticColors(
    val isDark: Boolean,
    val positiveText: Color,
    val positiveContainer: Color,
    val onPositiveContainer: Color,
    val negativeText: Color,
    val negativeContainer: Color,
    val onNegativeContainer: Color,
    val negativeBorder: Color,
    val warningText: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
    val infoText: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val summaryCardBg: Color,
    val summaryCardBorder: Color,
    val disabledText: Color,
    val actionPurchaseBg: Color,
    val actionPurchaseFg: Color,
    val actionSaleBg: Color,
    val actionSaleFg: Color,
    val actionPackingBg: Color,
    val actionPackingFg: Color,
    val actionPaymentBg: Color,
    val actionPaymentFg: Color,
    val actionExpenseBg: Color,
    val actionExpenseFg: Color
)

private val LightSemanticColors = KhataSemanticColors(
    isDark = false,
    positiveText = LightPositiveText,
    positiveContainer = LightPositiveContainer,
    onPositiveContainer = LightOnPositiveContainer,
    negativeText = LightError,
    negativeContainer = LightErrorContainer,
    onNegativeContainer = LightOnErrorContainer,
    negativeBorder = LightErrorBorder,
    warningText = LightWarningText,
    warningContainer = LightWarningContainer,
    onWarningContainer = LightOnWarningContainer,
    warningBorder = LightWarningBorder,
    infoText = LightInfoText,
    infoContainer = LightInfoContainer,
    onInfoContainer = LightOnInfoContainer,
    summaryCardBg = LightSummaryCardBg,
    summaryCardBorder = LightSummaryCardBorder,
    disabledText = LightDisabledText,
    actionPurchaseBg = LightActionPurchaseBg,
    actionPurchaseFg = Color.White,
    actionSaleBg = LightActionSaleBg,
    actionSaleFg = Color.White,
    actionPackingBg = LightActionPackingBg,
    actionPackingFg = Color.White,
    actionPaymentBg = LightActionPaymentBg,
    actionPaymentFg = Color.White,
    actionExpenseBg = LightSurface,
    actionExpenseFg = LightOnSurface
)

private val DarkSemanticColors = KhataSemanticColors(
    isDark = true,
    positiveText = DarkPositiveText,
    positiveContainer = DarkPositiveContainer,
    onPositiveContainer = DarkOnPositiveContainer,
    negativeText = DarkError,
    negativeContainer = DarkErrorContainer,
    onNegativeContainer = DarkOnErrorContainer,
    negativeBorder = DarkErrorBorder,
    warningText = DarkWarningText,
    warningContainer = DarkWarningContainer,
    onWarningContainer = DarkOnWarningContainer,
    warningBorder = DarkWarningBorder,
    infoText = DarkInfoText,
    infoContainer = DarkInfoContainer,
    onInfoContainer = DarkOnInfoContainer,
    summaryCardBg = DarkSummaryCardBg,
    summaryCardBorder = DarkSummaryCardBorder,
    disabledText = DarkDisabledText,
    actionPurchaseBg = DarkActionPurchaseBg,
    actionPurchaseFg = Color.White,
    actionSaleBg = DarkActionSaleBg,
    actionSaleFg = Color.White,
    actionPackingBg = DarkActionPackingBg,
    actionPackingFg = Color.White,
    actionPaymentBg = DarkActionPaymentBg,
    actionPaymentFg = Color.White,
    actionExpenseBg = DarkSurfaceVariant,
    actionExpenseFg = DarkOnSurface
)

val LocalKhataColors = staticCompositionLocalOf { LightSemanticColors }

object KhataTheme {
    val colors: KhataSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalKhataColors.current
}

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFFAF9F6),
    surfaceContainer = LightSurface,
    surfaceContainerHigh = Color(0xFFF3F1EC),
    surfaceContainerHighest = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0E1013),
    surfaceContainerLow = Color(0xFF171A1F),
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = Color(0xFF22272E),
    surfaceContainerHighest = DarkSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant
)

val KhataShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun MungfaliKhataTheme(
    darkTheme: Boolean = false, // Light mode is the explicit default
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalKhataColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = KhataShapes,
            content = content
        )
    }
}
