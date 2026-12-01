package com.nava.music.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.ThemeMode

val LocalIsDarkTheme = compositionLocalOf { true }
val LocalIsAmoledTheme = compositionLocalOf { false }

private val NavaDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF1A103D),
    primaryContainer = Color(0xFF2D225A),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF062538),
    secondaryContainer = Color(0xFF153247),
    onSecondaryContainer = Color(0xFFD8F3FF),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF3D0C26),
    background = Color(0xFF0E1015),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF141720),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E2230),
    onSurfaceVariant = Color(0xFF9CA3AF),
    surfaceContainerLowest = Color(0xFF0A0C10),
    surfaceContainerLow = Color(0xFF141720),
    surfaceContainer = Color(0xFF1A1E2A),
    surfaceContainerHigh = Color(0xFF222736),
    surfaceContainerHighest = Color(0xFF2B3144),
    outline = Color(0xFF374151),
    outlineVariant = Color(0xFF242938),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val NavaAmoledColorScheme = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF140B30),
    primaryContainer = Color(0xFF221947),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF041D2C),
    secondaryContainer = Color(0xFF0E2536),
    onSecondaryContainer = Color(0xFFD8F3FF),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF380921),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF121318),
    onSurfaceVariant = Color(0xFF9CA3AF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF08090C),
    surfaceContainer = Color(0xFF0E1015),
    surfaceContainerHigh = Color(0xFF151820),
    surfaceContainerHighest = Color(0xFF1C202B),
    outline = Color(0xFF2B303D),
    outlineVariant = Color(0xFF191C24),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val NavaLightColorScheme = lightColorScheme(
    primary = Color(0xFF6D28D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF0284C7),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFFDB2777),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFECEFF6),
    onSurfaceVariant = Color(0xFF5B6475),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F5FA),
    surfaceContainer = Color(0xFFEEF1F8),
    surfaceContainerHigh = Color(0xFFE6EAF3),
    surfaceContainerHighest = Color(0xFFDDE2EE),
    outline = Color(0xFFC5CCD9),
    outlineVariant = Color(0xFFE2E6F0),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF)
)

private val NavaTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp
    )
)

private val NavaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NavaTheme(
    themeMode: ThemeMode,
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isAmoled = themeMode == ThemeMode.AMOLED
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.AMOLED -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when {
        isAmoled -> NavaAmoledColorScheme
        isDark -> NavaDarkColorScheme
        else -> NavaLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val layoutDirection = if (language == AppLanguage.FA) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = if (language == AppLanguage.FA) PersianStrings else EnglishStrings

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalStrings provides strings,
        LocalIsDarkTheme provides isDark,
        LocalIsAmoledTheme provides isAmoled
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NavaTypography,
            shapes = NavaShapes,
            content = content
        )
    }
}
