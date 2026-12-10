package com.recopilavideos.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.recopilavideos.app.data.prefs.ThemeMode

/** Colores de marca (carmesí + azul marino sobre fondos cálidos). */
object Brand {
    val Crimson = Color(0xFFB3202A)
    val CrimsonDark = Color(0xFF8E1820)
    val CrimsonSoft = Color(0xFFFBE4E3)
    val Navy = Color(0xFF2A2F86)
    val NavySoft = Color(0xFFE6E7F6)
    val Cream = Color(0xFFFAF7F5)
    val Sand = Color(0xFFF3EEEA)
    val Line = Color(0xFFE7DDD9)
    val Ink = Color(0xFF1C1617)
    val Muted = Color(0xFF6E6264)
    val Success = Color(0xFF2E7D4F)
    val Warning = Color(0xFFA45F00)
}

private val LightColors = lightColorScheme(
    primary = Brand.Crimson,
    onPrimary = Color.White,
    primaryContainer = Brand.CrimsonSoft,
    onPrimaryContainer = Color(0xFF5C0E13),
    inversePrimary = Color(0xFFFFB3AE),
    secondary = Brand.Navy,
    onSecondary = Color.White,
    secondaryContainer = Brand.NavySoft,
    onSecondaryContainer = Color(0xFF14175A),
    tertiary = Brand.Navy,
    onTertiary = Color.White,
    tertiaryContainer = Brand.NavySoft,
    onTertiaryContainer = Color(0xFF14175A),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Brand.Cream,
    onBackground = Brand.Ink,
    surface = Brand.Cream,
    onSurface = Brand.Ink,
    surfaceVariant = Brand.Sand,
    onSurfaceVariant = Brand.Muted,
    surfaceTint = Color.Transparent,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE9E2DE),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Brand.Sand,
    surfaceContainerHigh = Color(0xFFEEE7E3),
    surfaceContainerHighest = Color(0xFFE8E0DC),
    outline = Color(0xFFB9ACA8),
    outlineVariant = Brand.Line,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB3AE),
    onPrimary = Color(0xFF680A12),
    primaryContainer = Color(0xFF8E1820),
    onPrimaryContainer = Color(0xFFFFDAD7),
    secondary = Color(0xFFBEC2FF),
    onSecondary = Color(0xFF1A1F6F),
    secondaryContainer = Color(0xFF323781),
    onSecondaryContainer = Color(0xFFE0E0FF),
    tertiary = Color(0xFFBEC2FF),
    onTertiary = Color(0xFF1A1F6F),
    tertiaryContainer = Color(0xFF323781),
    onTertiaryContainer = Color(0xFFE0E0FF),
    background = Color(0xFF151112),
    onBackground = Color(0xFFEDE0DF),
    surface = Color(0xFF151112),
    onSurface = Color(0xFFEDE0DF),
    surfaceVariant = Color(0xFF2A2324),
    onSurfaceVariant = Color(0xFFD6C2C1),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF100C0D),
    surfaceContainerLow = Color(0xFF1F1819),
    surfaceContainer = Color(0xFF241C1D),
    surfaceContainerHigh = Color(0xFF2E2627),
    surfaceContainerHighest = Color(0xFF393031),
    outline = Color(0xFF9F8C8B),
    outlineVariant = Color(0xFF3D3334),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun RecopilaTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) DarkColors else LightColors

    // Iconos de las barras del sistema acordes al tema elegido en la app.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
}
