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

private val LightColors = lightColorScheme(
    primary = HarvestGreen,
    onPrimary = Color.White,
    primaryContainer = HarvestGreenLight,
    onPrimaryContainer = HarvestGreenDark,
    secondary = RoastedAmber,
    onSecondary = Color.White,
    secondaryContainer = RoastedAmberLight,
    onSecondaryContainer = Color(0xFF5D2D00),
    tertiary = SlateTeal,
    onTertiary = Color.White,
    tertiaryContainer = SlateTealLight,
    onTertiaryContainer = Color(0xFF06323D),
    error = TerracottaRed,
    onError = Color.White,
    errorContainer = TerracottaRedLight,
    onErrorContainer = Color(0xFF690005),
    background = AlabasterBg,
    onBackground = InkPrimary,
    surface = PureWhiteSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftStoneSurface,
    onSurfaceVariant = InkSecondary,
    outline = BorderHairline,
    outlineVariant = Color(0xFFECE8E0)
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = Color(0xFF1A4722),
    onPrimaryContainer = Color(0xFFD2F3D6),
    secondary = Color(0xFFFFB74D),
    onSecondary = Color(0xFF3E1F00),
    secondaryContainer = Color(0xFF573000),
    onSecondaryContainer = Color(0xFFFFE0B2),
    tertiary = Color(0xFF64B5C9),
    onTertiary = Color(0xFF00303B),
    tertiaryContainer = Color(0xFF0A4958),
    onTertiaryContainer = Color(0xFFC5EEF7),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = DarkBg,
    onBackground = Color(0xFFECEFE9),
    surface = DarkSurface,
    onSurface = Color(0xFFECEFE9),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFC2C8BC),
    outline = DarkBorder,
    outlineVariant = Color(0xFF282D26)
)

val KhataShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MungfaliKhataTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = KhataShapes,
        content = content
    )
}
