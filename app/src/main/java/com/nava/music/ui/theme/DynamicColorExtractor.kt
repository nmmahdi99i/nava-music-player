package com.nava.music.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.nava.music.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class DynamicArtworkPalette(
    val gradientTop: Color,
    val gradientMiddle: Color,
    val gradientBottom: Color,
    val accent: Color,
    val onAccent: Color,
    val contentPrimary: Color,
    val contentSecondary: Color
)

/**
 * Extracts dominant artwork colors via AndroidX Palette API with guaranteed readable contrast
 * for Dark, AMOLED, and Light modes, smoothly animated over 500ms on track changes.
 */
@Composable
fun rememberDynamicArtworkPalette(
    track: Track?,
    isDark: Boolean = LocalIsDarkTheme.current,
    isAmoled: Boolean = LocalIsAmoledTheme.current
): DynamicArtworkPalette {
    val context = LocalContext.current
    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val fallbackSurface = MaterialTheme.colorScheme.background

    var rawSeedColor by remember { mutableStateOf<Color?>(null) }

    val artKey = remember(track?.id, track?.customArtworkPath, track?.albumId) {
        track?.let { "${it.id}_${it.customArtworkPath.orEmpty()}_${it.albumId}" }
    }

    LaunchedEffect(artKey) {
        rawSeedColor = if (track == null) {
            null
        } else {
            extractSeedColorFromTrack(context, track)
        }
    }

    val targetPalette = remember(rawSeedColor, isDark, isAmoled, fallbackPrimary, fallbackSurface) {
        buildContrastSafePalette(
            seed = rawSeedColor ?: fallbackPrimary,
            isDark = isDark,
            isAmoled = isAmoled,
            fallbackSurface = fallbackSurface
        )
    }

    val animSpec = tween<Color>(durationMillis = 500)
    val gradientTop by animateColorAsState(targetPalette.gradientTop, animSpec, label = "dynTop")
    val gradientMid by animateColorAsState(targetPalette.gradientMiddle, animSpec, label = "dynMid")
    val gradientBot by animateColorAsState(targetPalette.gradientBottom, animSpec, label = "dynBot")
    val accent by animateColorAsState(targetPalette.accent, animSpec, label = "dynAccent")
    val onAccent by animateColorAsState(targetPalette.onAccent, animSpec, label = "dynOnAccent")
    val contentPrimary by animateColorAsState(targetPalette.contentPrimary, animSpec, label = "dynText1")
    val contentSecondary by animateColorAsState(targetPalette.contentSecondary, animSpec, label = "dynText2")

    return DynamicArtworkPalette(
        gradientTop = gradientTop,
        gradientMiddle = gradientMid,
        gradientBottom = gradientBot,
        accent = accent,
        onAccent = onAccent,
        contentPrimary = contentPrimary,
        contentSecondary = contentSecondary
    )
}

private suspend fun extractSeedColorFromTrack(context: Context, track: Track): Color? =
    withContext(Dispatchers.IO) {
        try {
            val dataModel: Any = track.customArtworkPath
                ?.let(::File)
                ?.takeIf { it.exists() }
                ?: track.artworkUri

            val loader = ImageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(dataModel)
                .size(160)
                .allowHardware(false)
                .build()

            val result = loader.execute(request)
            val bitmap: Bitmap? = (result as? SuccessResult)
                ?.drawable
                ?.let { it as? BitmapDrawable }
                ?.bitmap

            if (bitmap == null || bitmap.isRecycled) return@withContext null

            val palette = Palette.from(bitmap)
                .maximumColorCount(12)
                .generate()

            val chosenSwatch = palette.vibrantSwatch
                ?: palette.dominantSwatch
                ?: palette.mutedSwatch
                ?: palette.darkVibrantSwatch
                ?: palette.lightVibrantSwatch

            chosenSwatch?.rgb?.let { Color(it) }
        } catch (_: Exception) {
            null
        }
    }

private fun buildContrastSafePalette(
    seed: Color,
    isDark: Boolean,
    isAmoled: Boolean,
    fallbackSurface: Color
): DynamicArtworkPalette {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    val hue = hsl[0]
    val sat = hsl[1]

    return if (isDark) {
        val richSat = sat.coerceIn(0.28f, 0.72f)
        val deepTop = Color(ColorUtils.HSLToColor(floatArrayOf(hue, richSat, if (isAmoled) 0.16f else 0.22f)))
        val deepMid = Color(ColorUtils.HSLToColor(floatArrayOf(hue, richSat * 0.85f, if (isAmoled) 0.07f else 0.11f)))
        val deepBottom = if (isAmoled) Color.Black else lerp(fallbackSurface, deepMid, 0.35f)

        val accentColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat.coerceIn(0.45f, 0.85f), 0.72f)))
        val onAccentColor = if (accentColor.luminance() > 0.45f) Color(0xFF11131A) else Color.White

        DynamicArtworkPalette(
            gradientTop = deepTop,
            gradientMiddle = deepMid,
            gradientBottom = deepBottom,
            accent = accentColor,
            onAccent = onAccentColor,
            contentPrimary = Color(0xFFF8FAFC),
            contentSecondary = Color(0xFFB8C0D2)
        )
    } else {
        // Light mode: ultra-clean soft pastel tint with guaranteed dark readable typography
        val pastelSat = sat.coerceIn(0.20f, 0.55f)
        val pastelTop = Color(ColorUtils.HSLToColor(floatArrayOf(hue, pastelSat, 0.89f)))
        val pastelMid = Color(ColorUtils.HSLToColor(floatArrayOf(hue, pastelSat * 0.75f, 0.94f)))
        val pastelBottom = Color(0xFFF9FAFD)

        val accentColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat.coerceIn(0.45f, 0.80f), 0.40f)))
        val onAccentColor = Color.White

        DynamicArtworkPalette(
            gradientTop = pastelTop,
            gradientMiddle = pastelMid,
            gradientBottom = pastelBottom,
            accent = accentColor,
            onAccent = onAccentColor,
            contentPrimary = Color(0xFF111827),
            contentSecondary = Color(0xFF4B5563)
        )
    }
}
