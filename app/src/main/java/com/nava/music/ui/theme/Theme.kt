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
    barBackground = Color(0xF0141824),
    barBorder = Color(0x24FFFFFF),
    glowPrimary = Color(0x26A78BFA),
    glowSecondary = Color(0x1C38BDF8)
)

private val AmoledGlassTokens = GlassTokens(
    cardTop = Color(0xFF12141C),
    cardBottom = Color(0xFF0A0B10),
    cardBorder = Color(0x26FFFFFF),
    barBackground = Color(0xF508090D),
    barBorder = Color(0x24FFFFFF),
    glowPrimary = Color.Transparent,
    glowSecondary = Color.Transparent
)

private val LightGlassTokens = GlassTokens(
    cardTop = Color(0xECFFFFFF),
    cardBottom = Color(0xDCF1F4FB),
    cardBorder = Color(0xC0FFFFFF),
    barBackground = Color(0xF5FFFFFF),
    barBorder = Color(0x226D28D9),
    glowPrimary = Color(0x1A8B5CF6),
    glowSecondary = Color(0x160EA5E9)
)

private val OceanGlassTokens = GlassTokens(
    cardTop = Color(0xCC11263B),
    cardBottom = Color(0xB80A1929),
    cardBorder = Color(0x2B7DD3FC),
    barBackground = Color(0xF0081523),
    barBorder = Color(0x2638BDF8),
    glowPrimary = Color(0x260EA5E9),
    glowSecondary = Color(0x1C2DD4BF)
)

private val EmeraldGlassTokens = GlassTokens(
    cardTop = Color(0xCC102B22),
    cardBottom = Color(0xB8091A14),
    cardBorder = Color(0x2A6EE7B7),
    barBackground = Color(0xF0081812),
    barBorder = Color(0x2634D399),
    glowPrimary = Color(0x2410B981),
    glowSecondary = Color(0x1A2DD4BF)
)

private val CrimsonGlassTokens = GlassTokens(
    cardTop = Color(0xCC361720),
    cardBottom = Color(0xB8210E14),
    cardBorder = Color(0x2AFDA4AF),
    barBackground = Color(0xF01D0C11),
    barBorder = Color(0x26FB7185),
    glowPrimary = Color(0x26F43F5E),
    glowSecondary = Color(0x1DF97316)
)

private val RoseGlassTokens = GlassTokens(
    cardTop = Color(0xCC311A35),
    cardBottom = Color(0xB81E0F21),
    cardBorder = Color(0x2BF9A8D4),
    barBackground = Color(0xF01A0D1D),
    barBorder = Color(0x26F472B6),
    glowPrimary = Color(0x26EC4899),
    glowSecondary = Color(0x1CA855F7)
)

private val AmberGlassTokens = GlassTokens(
    cardTop = Color(0xCC302315),
    cardBottom = Color(0xB81E150C),
    cardBorder = Color(0x2AFCD34D),
    barBackground = Color(0xF019120A),
    barBorder = Color(0x26FBBF24),
    glowPrimary = Color(0x24F59E0B),
    glowSecondary = Color(0x1CEA580C)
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

private val NavaOceanColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF062436),
    primaryContainer = Color(0xFF0F3854),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042B27),
    secondaryContainer = Color(0xFF0D3D38),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFF818CF8),
    onTertiary = Color(0xFF1A1E4D),
    background = Color(0xFF060E18),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0B1726),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF132438),
    onSurfaceVariant = Color(0xFF9BB4CC),
    surfaceContainerLowest = Color(0xFF040910),
    surfaceContainerLow = Color(0xFF0A1524),
    surfaceContainer = Color(0xFF0F1F33),
    surfaceContainerHigh = Color(0xFF162B44),
    surfaceContainerHighest = Color(0xFF1E3755),
    outline = Color(0xFF2F4C6B),
    outlineVariant = Color(0xFF1B3148),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val NavaEmeraldColorScheme = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF04291B),
    primaryContainer = Color(0xFF0D402E),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042B27),
    secondaryContainer = Color(0xFF0E3C37),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF382602),
    background = Color(0xFF06130E),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0B1F17),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF132F23),
    onSurfaceVariant = Color(0xFF96B8AA),
    surfaceContainerLowest = Color(0xFF040C09),
    surfaceContainerLow = Color(0xFF0A1B14),
    surfaceContainer = Color(0xFF10261D),
    surfaceContainerHigh = Color(0xFF163327),
    surfaceContainerHighest = Color(0xFF1D4233),
    outline = Color(0xFF2C5444),
    outlineVariant = Color(0xFF1A362B),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val NavaCrimsonColorScheme = darkColorScheme(
    primary = Color(0xFFFB7185),
    onPrimary = Color(0xFF3B0712),
    primaryContainer = Color(0xFF591627),
    onPrimaryContainer = Color(0xFFFFE4E6),
    secondary = Color(0xFFFB923C),
    onSecondary = Color(0xFF3B1703),
    secondaryContainer = Color(0xFF54250A),
    onSecondaryContainer = Color(0xFFFFEDD5),
    tertiary = Color(0xFFE879F9),
    onTertiary = Color(0xFF38073F),
    background = Color(0xFF14080B),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1F0D12),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF2F141C),
    onSurfaceVariant = Color(0xFFC9A4AE),
    surfaceContainerLowest = Color(0xFF0E0507),
    surfaceContainerLow = Color(0xFF1A0B0F),
    surfaceContainer = Color(0xFF241016),
    surfaceContainerHigh = Color(0xFF31161E),
    surfaceContainerHighest = Color(0xFF3F1D27),
    outline = Color(0xFF592D3A),
    outlineVariant = Color(0xFF3B1D26),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A)
)

private val NavaRoseColorScheme = darkColorScheme(
    primary = Color(0xFFF472B6),
    onPrimary = Color(0xFF3D0824),
    primaryContainer = Color(0xFF5A153A),
    onPrimaryContainer = Color(0xFFFCE7F3),
    secondary = Color(0xFFC084FC),
    onSecondary = Color(0xFF2E0B4F),
    secondaryContainer = Color(0xFF451C6E),
    onSecondaryContainer = Color(0xFFF3E8FF),
    tertiary = Color(0xFFFDBA74),
    onTertiary = Color(0xFF3B1903),
    background = Color(0xFF120915),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1D0F21),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF2B1831),
    onSurfaceVariant = Color(0xFFC4A5CB),
    surfaceContainerLowest = Color(0xFF0C050E),
    surfaceContainerLow = Color(0xFF180C1C),
    surfaceContainer = Color(0xFF221227),
    surfaceContainerHigh = Color(0xFF2E1934),
    surfaceContainerHighest = Color(0xFF3B2143),
    outline = Color(0xFF54325D),
    outlineVariant = Color(0xFF371F3E),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val NavaAmberColorScheme = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF382402),
    primaryContainer = Color(0xFF52360A),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFFFB923C),
    onSecondary = Color(0xFF3B1703),
    secondaryContainer = Color(0xFF54270B),
    onSecondaryContainer = Color(0xFFFFEDD5),
    tertiary = Color(0xFFFDA4AF),
    onTertiary = Color(0xFF3F0914),
    background = Color(0xFF120D07),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1C150C),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF2B2013),
    onSurfaceVariant = Color(0xFFC7B299),
    surfaceContainerLowest = Color(0xFF0C0904),
    surfaceContainerLow = Color(0xFF18120A),
    surfaceContainer = Color(0xFF22190E),
    surfaceContainerHigh = Color(0xFF2E2213),
    surfaceContainerHighest = Color(0xFF3C2D1A),
    outline = Color(0xFF57422A),
    outlineVariant = Color(0xFF392A19),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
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
    borderWidth: Dp = 0.85.dp,
    tint: Color? = null
): Modifier {
    val glass = LocalGlassTokens.current
    val topColor = tint?.copy(alpha = 0.20f) ?: glass.cardTop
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
            color = glass.cardBorder,
            shape = shape
        )
}

@Composable
fun NavaAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isAmoled = LocalIsAmoledTheme.current
    if (isAmoled) {
        // مشکی خالص واقعی بدون گرادینت اضافه برای حداکثر سرعت رندر و صرفه‌جویی باتری
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
            content = content
        )
        return
    }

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
                    radius = 740f
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(glass.glowSecondary, Color.Transparent),
                    center = Offset(900f, 1250f),
                    radius = 820f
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
        ThemeMode.DARK,
        ThemeMode.AMOLED,
        ThemeMode.OCEAN,
        ThemeMode.EMERALD,
        ThemeMode.CRIMSON,
        ThemeMode.ROSE,
        ThemeMode.AMBER -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when (themeMode) {
        ThemeMode.DARK -> NavaDarkColorScheme
        ThemeMode.AMOLED -> NavaAmoledColorScheme
        ThemeMode.LIGHT -> NavaLightColorScheme
        ThemeMode.SYSTEM -> if (systemDark) NavaDarkColorScheme else NavaLightColorScheme
        ThemeMode.OCEAN -> NavaOceanColorScheme
        ThemeMode.EMERALD -> NavaEmeraldColorScheme
        ThemeMode.CRIMSON -> NavaCrimsonColorScheme
        ThemeMode.ROSE -> NavaRoseColorScheme
        ThemeMode.AMBER -> NavaAmberColorScheme
    }

    val glassTokens = when (themeMode) {
        ThemeMode.DARK -> DarkGlassTokens
        ThemeMode.AMOLED -> AmoledGlassTokens
        ThemeMode.LIGHT -> LightGlassTokens
        ThemeMode.SYSTEM -> if (systemDark) DarkGlassTokens else LightGlassTokens
        ThemeMode.OCEAN -> OceanGlassTokens
        ThemeMode.EMERALD -> EmeraldGlassTokens
        ThemeMode.CRIMSON -> CrimsonGlassTokens
        ThemeMode.ROSE -> RoseGlassTokens
        ThemeMode.AMBER -> AmberGlassTokens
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
