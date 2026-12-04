package com.jarves.mh.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.jarves.mh.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Semantic aliases measured from the reference default neutral theme (see REFERENCE.md).
val PocketOrange = Color(0xFF3B7CFF)
val PocketBlue = Color(0xFF93C5FD)
val PocketGreen = Color(0xFF76D6BC)
val PocketBackground = Color(0xFF0F0F0F)
val PocketSurface = Color(0xFF0F0F0F)
val PocketSurfaceVariant = Color(0xFF262729)
val PocketOutline = Color(0xFF74777D)
private val DarkColors = darkColorScheme(
    primary=Color(0xFF3B7CFF), onPrimary=Color.White,
    primaryContainer=Color(0xFF17284D),onPrimaryContainer=Color(0xFFD4E3FF),
    secondary=Color(0xFFD1D1D1),onSecondary=Color(0xFF18191B),secondaryContainer=Color(0xFF27282B),onSecondaryContainer=Color(0xFFF6F6F6),
    tertiary=Color(0xFF75D6B0),onTertiary=Color(0xFF00382D),
    background=PocketBackground,onBackground=Color(0xFFF6F6F6),
    surface=PocketSurface,onSurface=Color(0xFFF6F6F6),
    surfaceContainerLow=Color(0xFF18191B),surfaceContainer=Color(0xFF18191B),surfaceContainerHigh=Color(0xFF27282B),
    surfaceVariant=PocketSurfaceVariant,onSurfaceVariant=Color(0xFFA4A5A9),
    outline=PocketOutline,outlineVariant=Color(0xFF343538),
)
private val LightColors = lightColorScheme(
    primary=Color(0xFF205BFF),onPrimary=Color.White,
    primaryContainer=Color(0xFFEAF0FF),onPrimaryContainer=Color(0xFF1A1B1D),
    secondary=Color(0xFF494C50),onSecondary=Color.White,secondaryContainer=Color(0xFFF5F5F6),onSecondaryContainer=Color(0xFF1A1B1D),
    tertiary=Color(0xFF067647),onTertiary=Color.White,
    background=Color.White,onBackground=Color(0xFF1A1B1D),
    surface=Color.White,onSurface=Color(0xFF1A1B1D),
    surfaceContainerLow=Color(0xFFFAFAFA),surfaceContainer=Color(0xFFF5F5F6),surfaceContainerHigh=Color(0xFFF0F1F2),
    surfaceVariant=Color(0xFFF5F5F6),onSurfaceVariant=Color(0xFF5B5E62),
    outline=Color(0xFF7F8286),outlineVariant=Color(0xFFDFE0E2),
)
// Independently obtained from google/fonts, SIL OFL 1.1, bundled with its licence.
private val Inter = FontFamily(Font(R.font.inter_variable))
private fun type(size: Int, line: Int, weight: FontWeight = FontWeight(450)) =
    TextStyle(fontFamily=Inter,fontSize=size.sp,lineHeight=line.sp,fontWeight=weight)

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
            displayLarge=type(36,44,FontWeight.SemiBold),displayMedium=type(36,44,FontWeight.SemiBold),displaySmall=type(24,32,FontWeight.SemiBold),
            headlineLarge=type(24,32,FontWeight.SemiBold),headlineMedium=type(24,32,FontWeight.SemiBold),headlineSmall=type(20,30,FontWeight.SemiBold),
            titleLarge=type(20,30,FontWeight.SemiBold),titleMedium=type(15,24,FontWeight.Medium),titleSmall=type(13,20,FontWeight.Medium),
            bodyLarge=type(15,24),bodyMedium=type(13,20),bodySmall=type(12,18),
            labelLarge=type(13,20,FontWeight.Medium),labelMedium=type(12,18,FontWeight.Medium),labelSmall=type(11,16,FontWeight.Medium),
        ),
        shapes = Shapes(extraSmall=RoundedCornerShape(4.dp),small=RoundedCornerShape(8.dp),medium=RoundedCornerShape(12.dp),large=RoundedCornerShape(16.dp),extraLarge=RoundedCornerShape(20.dp)),
        content = content,
    )
}
