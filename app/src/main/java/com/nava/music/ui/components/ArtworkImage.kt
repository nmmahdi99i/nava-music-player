package com.nava.music.ui.components

import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.nava.music.domain.model.Track
import java.io.File
import java.util.Collections

private object ArtworkFailureCache {
    val failedKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())
}

@Composable
fun TrackArtworkImage(
    track: Track?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    shadowElevation: Dp = 0.dp,
    iconSize: Dp = 24.dp,
    decodeSizePx: Int = 220
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)

    val failureKey = remember(track?.id, track?.customArtworkPath, track?.albumId) {
        if (track == null) null
        else if (!track.customArtworkPath.isNullOrBlank()) "c_${track.customArtworkPath}"
        else "a_${track.albumId}"
    }

    var loadFailed by remember(failureKey) {
        mutableStateOf(failureKey != null && ArtworkFailureCache.failedKeys.contains(failureKey))
    }

    val model: Any? = remember(failureKey, track?.artworkUri) {
        if (track == null) null
        else if (!track.customArtworkPath.isNullOrBlank()) File(track.customArtworkPath)
        else track.artworkUri
    }

    val cacheKey = remember(failureKey, decodeSizePx) {
        failureKey?.let { "${it}_$decodeSizePx" }
    }

    val baseModifier = if (shadowElevation > 0.dp) {
        modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.28f),
            spotColor = Color.Black.copy(alpha = 0.30f)
        )
    } else {
        modifier
    }

    Box(
        modifier = baseModifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (model == null || loadFailed) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(iconSize)
            )
        } else {
            val request = remember(model, cacheKey) {
                ImageRequest.Builder(context)
                    .data(model)
                    .size(decodeSizePx)
                    .memoryCacheKey(cacheKey)
                    .diskCacheKey(cacheKey)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = track?.title,
                contentScale = ContentScale.Crop,
                onError = {
                    if (failureKey != null) {
                        ArtworkFailureCache.failedKeys.add(failureKey)
                    }
                    loadFailed = true
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun FolderArtworkImage(
    artworkUri: Uri?,
    customArtworkPath: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)
    val failureKey = remember(artworkUri, customArtworkPath) {
        if (!customArtworkPath.isNullOrBlank()) "fc_$customArtworkPath"
        else artworkUri?.toString()?.let { "fu_$it" }
    }

    var loadFailed by remember(failureKey) {
        mutableStateOf(failureKey != null && ArtworkFailureCache.failedKeys.contains(failureKey))
    }

    val model: Any? = remember(failureKey) {
        if (!customArtworkPath.isNullOrBlank()) File(customArtworkPath) else artworkUri
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (model == null || loadFailed) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp)
            )
        } else {
            val request = remember(model, failureKey) {
                ImageRequest.Builder(context)
                    .data(model)
                    .size(160)
                    .memoryCacheKey(failureKey)
                    .diskCacheKey(failureKey)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = {
                    if (failureKey != null) {
                        ArtworkFailureCache.failedKeys.add(failureKey)
                    }
                    loadFailed = true
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun AnimatedEqualizer(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    if (!isPlaying) {
        Row(
            modifier = modifier.height(16.dp),
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            listOf(0.32f, 0.55f, 0.28f).forEach { fraction ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(16.dp * fraction)
                        .clip(RoundedCornerShape(2.dp))
                        .background(color)
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "eqTransition")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.20f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 340, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 490, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq3"
    )

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp * fraction)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}
