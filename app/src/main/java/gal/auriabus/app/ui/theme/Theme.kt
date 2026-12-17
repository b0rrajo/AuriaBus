package gal.auriabus.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

// Paleta AuriaBus, medida del logo.
val BrandTeal = Color(0xFF035F72)
val BrandTealDark = Color(0xFF02475A)
val BrandAmber = Color(0xFFEB9B02)
val BrandWater = Color(0xFF7CA8B2)

private val LightColors = lightColorScheme(
    primary = BrandTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBFE6EE),
    onPrimaryContainer = Color(0xFF012A33),
    secondary = BrandAmber,
    onSecondary = Color(0xFF2B1B00),
    secondaryContainer = Color(0xFFFFE2AC),
    onSecondaryContainer = Color(0xFF3A2500),
    tertiary = BrandWater,
    onTertiary = Color(0xFF0B2A31),
    background = Color(0xFFF5FAFB),
    onBackground = Color(0xFF0F2227),
    surface = Color.White,
    onSurface = Color(0xFF0F2227),
    surfaceVariant = Color(0xFFDCE9EC),
    onSurfaceVariant = Color(0xFF3F5257),
    surfaceContainer = Color(0xFFEAF3F5),
    surfaceContainerHigh = Color(0xFFE2EEF1),
    outline = Color(0xFF6F8388),
    outlineVariant = Color(0xFFC0D0D4),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD0E2),
    onPrimary = Color(0xFF00363F),
    primaryContainer = BrandTeal,
    onPrimaryContainer = Color(0xFFCDF2F9),
    secondary = Color(0xFFFFB94A),
    onSecondary = Color(0xFF3A2500),
    secondaryContainer = Color(0xFF6A4500),
    onSecondaryContainer = Color(0xFFFFE2AC),
    tertiary = BrandWater,
    onTertiary = Color(0xFF0B2A31),
    background = Color(0xFF0B1A1E),
    onBackground = Color(0xFFDCEBEE),
    surface = Color(0xFF10242A),
    onSurface = Color(0xFFDCEBEE),
    surfaceVariant = Color(0xFF2A3F45),
    onSurfaceVariant = Color(0xFFB5C8CD),
    surfaceContainer = Color(0xFF152B31),
    surfaceContainerHigh = Color(0xFF1C343B),
    outline = Color(0xFF7F9499),
    outlineVariant = Color(0xFF34494F),
)

private val Base = Typography()
private val AppTypography = Typography(
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/** Tema de marca: colores fijos (sin color dinámico de Android) en claro y oscuro. */
@Composable
fun AuriaBusTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppTypography, content = content)
}
