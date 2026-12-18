package io.github.adrianss31.foglia.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.adrianss31.foglia.R

// Mercato & Foglia — Daylight Kitchen (Light)
private val LightColors = lightColorScheme(
    primary = Color(0xFF205B3C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCBE8D5),
    onPrimaryContainer = Color(0xFF0B331E),
    secondary = Color(0xFF44564A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3EAE0),
    onSecondaryContainer = Color(0xFF16241B),
    tertiary = Color(0xFFC84718),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFCE0D3),
    onTertiaryContainer = Color(0xFF5A1C05),
    background = Color(0xFFF3F5EF),
    onBackground = Color(0xFF16241B),
    surface = Color(0xFFF8FAF5),
    onSurface = Color(0xFF16241B),
    surfaceVariant = Color(0xFFECF1E6),
    onSurfaceVariant = Color(0xFF44564A),
    surfaceContainerLow = Color(0xFFECF1E6),
    surfaceContainer = Color(0xFFE3EAE0),
    surfaceContainerHigh = Color(0xFFD8E2D4),
    outline = Color(0xFF6E7E73),
    outlineVariant = Color(0xFFCBD5C5)
)

// Mercato & Foglia — Evening Kitchen (Dark)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF7CD49E),
    onPrimary = Color(0xFF082E19),
    primaryContainer = Color(0xFF1A452D),
    onPrimaryContainer = Color(0xFFC8EED6),
    secondary = Color(0xFFA8B8AC),
    onSecondary = Color(0xFF16241B),
    secondaryContainer = Color(0xFF222E26),
    onSecondaryContainer = Color(0xFFEBF0E8),
    tertiary = Color(0xFFFF875A),
    onTertiary = Color(0xFF3D1100),
    tertiaryContainer = Color(0xFF5C220B),
    onTertiaryContainer = Color(0xFFFFD8C8),
    background = Color(0xFF111613),
    onBackground = Color(0xFFEBF0E8),
    surface = Color(0xFF161D18),
    onSurface = Color(0xFFEBF0E8),
    surfaceVariant = Color(0xFF1C251F),
    onSurfaceVariant = Color(0xFFA8B8AC),
    surfaceContainerLow = Color(0xFF1C251F),
    surfaceContainer = Color(0xFF222E26),
    surfaceContainerHigh = Color(0xFF2A382F),
    outline = Color(0xFF6E7E73),
    outlineVariant = Color(0xFF2D3C32)
)

@OptIn(ExperimentalTextApi::class)
val BricolageFontFamily = FontFamily(
    Font(
        resId = R.font.bricolage_grotesque_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.bricolage_grotesque_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.bricolage_grotesque_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

@OptIn(ExperimentalTextApi::class)
val ManropeFontFamily = FontFamily(
    Font(
        resId = R.font.manrope_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.manrope_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.manrope_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.manrope_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

private val FogliaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = BricolageFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = BricolageFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = BricolageFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = BricolageFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum"
    ),
    titleMedium = TextStyle(
        fontFamily = BricolageFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp
    ),
    titleSmall = TextStyle(
        fontFamily = BricolageFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp
    )
)

@Composable
fun FogliaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FogliaTypography,
        content = content
    )
}

fun categoryColor(category: String, isDark: Boolean): Color = when (category) {
    "Primi" -> if (isDark) Color(0xFF7CD49E) else Color(0xFF205B3C)
    "Secondi" -> if (isDark) Color(0xFF8AC4EE) else Color(0xFF2D5A7B)
    "Dolci" -> if (isDark) Color(0xFFF4A582) else Color(0xFFA34A28)
    "Antipasti" -> if (isDark) Color(0xFFE9C46A) else Color(0xFF9C6B14)
    "Contorni" -> if (isDark) Color(0xFFA3D977) else Color(0xFF4B7A2C)
    "Piatti unici" -> if (isDark) Color(0xFFC5A3E6) else Color(0xFF6B468E)
    "Colazioni" -> if (isDark) Color(0xFFF2B5C4) else Color(0xFF9E425D)
    "Zuppe" -> if (isDark) Color(0xFFF09C94) else Color(0xFF8E443D)
    "Bevande" -> if (isDark) Color(0xFF6FD6DF) else Color(0xFF1D6E75)
    else -> if (isDark) Color(0xFF7CD49E) else Color(0xFF205B3C)
}
