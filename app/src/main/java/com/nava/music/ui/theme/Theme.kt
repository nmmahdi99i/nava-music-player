package com.nava.music.ui.theme

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.ThemeMode

@Immutable
data class GlassTokens(
    val cardTop: Color,
    val cardBottom: Color,
    val cardBorder: Color,
    val barBackground: Color,
    val barBorder: Color,
    val glowPrimary: Color,
    val glowSecondary: Color
)

private val DarkGlassTokens = GlassTokens(
    cardTop = Color(0xCC22283A),
    cardBottom = Color(0xB8151925),
    cardBorder = Color(0x28FFFFFF),
    barBackground = Color(0xE6141824),
    barBorder = Color(0x24FFFFFF),
    glowPrimary = Color(0x2EA78BFA),
    glowSecondary = Color(0x2238BDF8)
)

private val AmoledGlassTokens = GlassTokens(
    cardTop = Color(0xCC161822),
    cardBottom = Color(0xC40A0B10),
    cardBorder = Color(0x24FFFFFF),
    barBackground = Color(0xEC090A0F),
    barBorder = Color(0x22FFFFFF),
    glowPrimary = Color(0x20A78BFA),
    glowSecondary = Color(0x1838BDF8)
)

private val LightGlassTokens = GlassTokens(
    cardTop = Color(0xE6FFFFFF),
    cardBottom = Color(0xD6F1F4FB),
    cardBorder = Color(0xB8FFFFFF),
    barBackground = Color(0xEDFFFFFF),
    barBorder = Color(0x226D28D9),
    glowPrimary = Color(0x1E8B5CF6),
    glowSecondary = Color(0x1A0EA5E9)
)

val LocalIsDarkTheme = compositionLocalOf { true }
val LocalIsAmoledTheme = compositionLocalOf { false }
val LocalGlassTokens = compositionLocalOf { DarkGlassTokens }

private val NavaDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF170D36),
    primaryContainer = Color(0xFF2D225A),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF062538),
    secondaryContainer = Color(0xFF153247),
    onSecondaryContainer = Color(0xFFD8F3FF),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF3D0C26),
    background = Color(0xFF0A0D14),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF121622),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1C2131),
    onSurfaceVariant = Color(0xFFA0AEC0),
    surfaceContainerLowest = Color(0xFF07090F),
    surfaceContainerLow = Color(0xFF121622),
    surfaceContainer = Color(0xFF181D2C),
    surfaceContainerHigh = Color(0xFF21273A),
    surfaceContainerHighest = Color(0xFF2B3249),
    outline = Color(0xFF3A4358),
    outlineVariant = Color(0xFF252C3E),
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
    surfaceContainerLow = Color(0xFF090A0F),
    surfaceContainer = Color(0xFF101219),
    surfaceContainerHigh = Color(0xFF161923),
    surfaceContainerHighest = Color(0xFF1E2230),
    outline = Color(0xFF2D3342),
    outlineVariant = Color(0xFF1C202B),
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
    background = Color(0xFFF4F6FC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE9EDF7),
    onSurfaceVariant = Color(0xFF566176),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4FB),
    surfaceContainer = Color(0xFFEAEFF9),
    surfaceContainerHigh = Color(0xFFE2E8F5),
    surfaceContainerHighest = Color(0xFFD9E1F1),
    outline = Color(0xFFC2CADB),
    outlineVariant = Color(0xFFDFE5F2),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF)
)

private val NavaTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 11.5.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp)
)

private val NavaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun Modifier.navaGlassCard(
    shape: Shape = RoundedCornerShape(20.dp),
    borderWidth: Dp = 0.9.dp,
    tint: Color? = null
): Modifier {
    val glass = LocalGlassTokens.current
    val topColor = tint?.copy(alpha = 0.22f) ?: glass.cardTop
    val bottomColor = tint?.copy(alpha = 0.10f) ?: glass.cardBottom
    return this
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = listOf(topColor, bottomColor)
            )
        )
        .border(
            width = borderWidth,
            brush = Brush.linearGradient(
                colors = listOf(
                    glass.cardBorder,
                    glass.cardBorder.copy(alpha = glass.cardBorder.alpha * 0.35f)
                )
            ),
            shape = shape
        )
}

@Composable
fun NavaAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassTokens.current
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .background(
                Brush.radialGradient(
                    colors = listOf(glass.glowPrimary, Color.Transparent),
                    center = Offset(180f, 120f),
                    radius = 780f
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(glass.glowSecondary, Color.Transparent),
                    center = Offset(920f, 1280f),
                    radius = 860f
                )
            ),
        content = content
    )
}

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

    val glassTokens = when {
        isAmoled -> AmoledGlassTokens
        isDark -> DarkGlassTokens
        else -> LightGlassTokens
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
        LocalIsAmoledTheme provides isAmoled,
        LocalGlassTokens provides glassTokens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NavaTypography,
            shapes = NavaShapes,
            content = content
        )
    }
}
