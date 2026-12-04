package com.jarves.mh.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val PocketOrange = Color(0xFFB7B8FF)
val PocketBlue = Color(0xFF93C5FD)
val PocketGreen = Color(0xFF76D6BC)
val PocketBackground = Color(0xFF10121B)
val PocketSurface = Color(0xFF181B28)
val PocketSurfaceVariant = Color(0xFF252A3B)
val PocketOutline = Color(0xFF697087)

private val DarkColors = darkColorScheme(
    primary = PocketOrange,
    onPrimary = Color(0xFF24235B),
    primaryContainer = Color(0xFF363574),
    onPrimaryContainer = Color(0xFFE3DFFF),
    secondary = PocketBlue,
    onSecondary = Color(0xFF102F52),
    secondaryContainer = Color(0xFF263C50),
    onSecondaryContainer = Color(0xFFCCE5FF),
    tertiaryContainer = Color(0xFF144F43),
    onTertiaryContainer = Color(0xFFA2F2D8),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF65332F),
    onErrorContainer = Color(0xFFFFDAD5),
    tertiary = PocketGreen,
    onTertiary = Color(0xFF00382D),
    background = PocketBackground,
    onBackground = Color(0xFFE5E6F2),
    surface = PocketSurface,
    surfaceContainerLow = Color(0xFF1C2030),
    surfaceContainer = Color(0xFF252A3B),
    surfaceContainerHigh = Color(0xFF2D3348),
    onSurface = Color(0xFFE5E6F2),
    surfaceVariant = PocketSurfaceVariant,
    onSurfaceVariant = Color(0xFFBDC2D8),
    outline = PocketOutline,
    outlineVariant = Color(0xFF41485F),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF4F46A5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5DEFF),
    onPrimaryContainer = Color(0xFF20194C),
    secondary = Color(0xFF285D8A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD8E9FA),
    onSecondaryContainer = Color(0xFF12344F),
    tertiaryContainer = Color(0xFFB2F1DC),
    onTertiaryContainer = Color(0xFF002D22),
    tertiary = Color(0xFF006B55),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F5FC),
    onBackground = Color(0xFF1B1C2B),
    surface = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFEDF7),
    surfaceContainer = Color(0xFFE7E6F2),
    surfaceContainerHigh = Color(0xFFDFDEED),
    onSurface = Color(0xFF1B1C2B),
    surfaceVariant = Color(0xFFE7E6F2),
    onSurfaceVariant = Color(0xFF55596E),
    outline = Color(0xFF767A90),
    outlineVariant = Color(0xFFC8C7D9),
)

enum class AppThemeMode { SYSTEM, DARK, LIGHT }

@Composable
fun PocketTheme(themeMode: AppThemeMode = AppThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    MaterialTheme(
        colorScheme = if (isDark) DarkColors else LightColors,
        typography = Typography(
            displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold),
            headlineMedium = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
            titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
            titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
            labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
            labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
        ),
        shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)),
        content = content,
    )
}
