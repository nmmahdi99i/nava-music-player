package com.nava.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nava.music.domain.model.Track
import com.nava.music.ui.theme.LocalGlassTokens
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.formatDuration
import kotlinx.coroutines.launch

private val TrackRowShape = RoundedCornerShape(16.dp)
private val TrackArtOverlayShape = RoundedCornerShape(12.dp)

@Composable
fun TrackRow(
    track: Track,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMetadata: () -> Unit,
    onShowDetails: (() -> Unit)? = null,
    onShareTrack: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onHideTrack: (() -> Unit)? = null,
    onUnhideTrack: (() -> Unit)? = null,
    onDeleteFromDevice: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val glass = LocalGlassTokens.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var menuExpanded by remember { mutableStateOf(false) }

    val edgeSafeMarginPx = with(density) { 36.dp.toPx() }
    val triggerThresholdPx = with(density) { 78.dp.toPx() }
    val maxDragPx = with(density) { 112.dp.toPx() }
    val swipeOffsetX = remember { Animatable(0f) }

    val rowBgColor = when {
        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.26f)
        isCurrentTrack -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.44f)
        else -> glass.cardTop.copy(alpha = 0.42f)
    }

    val rowBorderColor = when {
        isSelected || isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        isCurrentTrack -> MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
        else -> glass.cardBorder.copy(alpha = 0.42f)
    }

    val formattedDuration = remember(track.durationMs) { formatDuration(track.durationMs) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(TrackRowShape)
            .pointerInput(track.id, isSelectionMode) {
                if (isSelectionMode) return@pointerInput
                var gestureAllowed = false
                var hapticFired = false

                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        gestureAllowed = startOffset.x > edgeSafeMarginPx &&
                            startOffset.x < (size.width - edgeSafeMarginPx)
                        hapticFired = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!gestureAllowed) return@detectHorizontalDragGestures
                        val nextOffset = (swipeOffsetX.value + dragAmount).coerceIn(0f, maxDragPx)
                        if (nextOffset > 0f) {
                            change.consume()
                            scope.launch { swipeOffsetX.snapTo(nextOffset) }
                            if (!hapticFired && nextOffset >= triggerThresholdPx) {
                                hapticFired = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    },
                    onDragEnd = {
                        val shouldTrigger = gestureAllowed && swipeOffsetX.value >= triggerThresholdPx
                        scope.launch {
                            swipeOffsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )
                        }
                        if (shouldTrigger) {
                            onPlayNext()
                        }
                        gestureAllowed = false
                    },
                    onDragCancel = {
                        gestureAllowed = false
                        scope.launch { swipeOffsetX.animateTo(0f) }
                    }
                )
            }
    ) {
        if (swipeOffsetX.value > 1f) {
            val swipeFraction = (swipeOffsetX.value / triggerThresholdPx).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        MaterialTheme.colorScheme.secondaryContainer.copy(
                            alpha = 0.45f + (0.55f * swipeFraction)
                        )
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = AbsoluteAlignment.CenterLeft
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QueuePlayNext,
                        contentDescription = strings.playNext,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.playNext,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = swipeOffsetX.value }
                .clip(TrackRowShape)
                .background(
                    if (swipeOffsetX.value > 1f) MaterialTheme.colorScheme.surfaceContainer
                    else rowBgColor
                )
                .border(
                    width = if (isHighlighted || isSelected) 1.3.dp else 0.65.dp,
                    color = rowBorderColor,
                    shape = TrackRowShape
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        if (onLongClick != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        }
                    }
                )
                .padding(horizontal = 10.dp, vertical = 8.5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center) {
                TrackArtworkImage(
                    track = track,
                    cornerRadius = 12.dp,
                    shadowElevation = 0.dp,
                    iconSize = 22.dp,
                    decodeSizePx = 144,
                    modifier = Modifier.size(50.dp)
                )
                if (isCurrentTrack) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(TrackArtOverlayShape)
                            .background(Color.Black.copy(alpha = 0.50f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedEqualizer(
                            isPlaying = isPlaying,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = bidiSafeText(track.title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrentTrack) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrentTrack) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.5.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = bidiSafeText(track.artist),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                    Text(
                        text = formattedDuration,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                }
            }

            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(24.dp)
                )
            } else {
                if (track.isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(16.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (menuExpanded) {
                        DropdownMenu(
                            expanded = true,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.playNext) },
                                leadingIcon = { Icon(Icons.Rounded.QueuePlayNext, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onPlayNext()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (track.isFavorite) strings.removeFromFavorites else strings.addToFavorites)
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = null,
                                        tint = if (track.isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleFavorite()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.addToPlaylist) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToPlaylist()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.editTrackInfo) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEditMetadata()
                                }
                            )
                            if (onShowDetails != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.trackDetails) },
                                    leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onShowDetails()
                                    }
                                )
                            }
                            if (onShareTrack != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.shareTrack) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onShareTrack()
                                    }
                                )
                            }
                            if (onRemoveFromPlaylist != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(text = strings.removeFromPlaylist, color = MaterialTheme.colorScheme.error)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRemoveFromPlaylist()
                                    }
                                )
                            }
                            if (onHideTrack != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.hideTrack) },
                                    leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onHideTrack()
                                    }
                                )
                            }
                            if (onUnhideTrack != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.unhideTrack) },
                                    leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onUnhideTrack()
                                    }
                                )
                            }
                            if (onDeleteFromDevice != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(text = strings.deleteFromDevice, color = MaterialTheme.colorScheme.error)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteForever,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDeleteFromDevice()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
