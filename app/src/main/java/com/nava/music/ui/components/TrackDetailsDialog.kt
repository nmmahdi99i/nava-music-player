package com.nava.music.ui.components

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nava.music.domain.model.Track
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.formatDuration
import com.nava.music.ui.theme.navaGlassCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AsyncTrackDetails(
    val fileName: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val isLoading: Boolean = true
)

@Composable
fun TrackDetailsSheet(
    track: Track,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var asyncDetails by remember(track.id) { mutableStateOf(AsyncTrackDetails(isLoading = true)) }

    LaunchedEffect(track.id, track.contentUri) {
        asyncDetails = AsyncTrackDetails(isLoading = true)
        asyncDetails = loadAsyncTrackDetails(context, track)
    }

    val formattedSize = remember(track.sizeBytes, strings.detailsUnknown) {
        formatFileSize(track.sizeBytes, strings.detailsUnknown)
    }
    val formattedFormat = remember(track.mimeType, strings.detailsUnknown) {
        formatMimeType(track.mimeType, strings.detailsUnknown)
    }
    val formattedDuration = remember(track.durationMs) {
        formatDuration(track.durationMs)
    }
    val formattedDateAdded = remember(track.dateAddedSec, strings.detailsUnknown) {
        formatDateAdded(track.dateAddedSec, strings.detailsUnknown)
    }
    val bitrateText = when {
        asyncDetails.isLoading -> null
        asyncDetails.bitrateKbps != null && asyncDetails.bitrateKbps!! > 0 ->
            ltrIsolate("${asyncDetails.bitrateKbps} kbps")
        else -> strings.detailsUnknown
    }
    val sampleRateText = when {
        asyncDetails.isLoading -> null
        asyncDetails.sampleRateHz != null && asyncDetails.sampleRateHz!! > 0 ->
            ltrIsolate(formatSampleRate(asyncDetails.sampleRateHz!!))
        else -> strings.detailsUnknown
    }
    val fileNameText = when {
        asyncDetails.isLoading -> null
        !asyncDetails.fileName.isNullOrBlank() -> ltrIsolate(asyncDetails.fileName!!)
        else -> strings.detailsUnknown
    }
    val folderDisplay = track.relativePath.trimEnd('/').ifBlank { strings.internalStorage }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Title Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.trackDetails,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = strings.close,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Glass Header Card with Artwork + Track Title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(18.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtworkImage(
                    track = track,
                    cornerRadius = 12.dp,
                    shadowElevation = 0.dp,
                    iconSize = 24.dp,
                    decodeSizePx = 160,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bidiSafeText(track.title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = bidiSafeText(track.artist),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Track Metadata Section
            DetailSectionCard(title = strings.detailsSectionMedia) {
                DetailInfoRow(label = strings.detailsTitle, value = bidiSafeText(track.title))
                DetailDivider()
                DetailInfoRow(label = strings.detailsArtist, value = bidiSafeText(track.artist))
                DetailDivider()
                DetailInfoRow(label = strings.detailsAlbum, value = bidiSafeText(track.album))
            }

            // Audio Specs Section
            DetailSectionCard(title = strings.detailsSectionAudio) {
                DetailInfoRow(label = strings.detailsFormat, value = ltrIsolate(formattedFormat))
                DetailDivider()
                DetailInfoRow(label = strings.detailsDuration, value = ltrIsolate(formattedDuration))
                DetailDivider()
                DetailInfoRow(
                    label = strings.detailsBitrate,
                    value = bitrateText,
                    isLoading = asyncDetails.isLoading
                )
                DetailDivider()
                DetailInfoRow(
                    label = strings.detailsSampleRate,
                    value = sampleRateText,
                    isLoading = asyncDetails.isLoading
                )
            }

            // File & Storage Section
            DetailSectionCard(title = strings.detailsSectionFile) {
                DetailInfoRow(
                    label = strings.detailsFileName,
                    value = fileNameText,
                    isLoading = asyncDetails.isLoading
                )
                DetailDivider()
                DetailInfoRow(label = strings.detailsFileSize, value = ltrIsolate(formattedSize))
                DetailDivider()
                DetailInfoRow(
                    label = strings.detailsFolder,
                    value = if (track.relativePath.isBlank()) folderDisplay else ltrIsolate(folderDisplay)
                )
            }

            // Library Stats Section
            DetailSectionCard(title = strings.detailsSectionLibrary) {
                DetailInfoRow(label = strings.detailsDateAdded, value = ltrIsolate(formattedDateAdded))
                DetailDivider()
                DetailInfoRow(
                    label = strings.detailsPlayCount,
                    value = strings.detailsPlayCountTimes(track.playCount)
                )
            }
        }
    }
}

@Composable
private fun DetailSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navaGlassCard(shape = RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun DetailInfoRow(
    label: String,
    value: String?,
    isLoading: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        if (isLoading && value == null) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Text(
                text = value.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@Composable
private fun DetailDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        thickness = 0.6.dp
    )
}

private suspend fun loadAsyncTrackDetails(
    context: Context,
    track: Track
): AsyncTrackDetails = withContext(Dispatchers.IO) {
    val fileName = runCatching {
        context.contentResolver.query(
            track.contentUri,
            arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val col = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                if (col >= 0) cursor.getString(col)?.takeIf { it.isNotBlank() } else null
            } else null
        }
    }.getOrNull() ?: track.contentUri.lastPathSegment?.takeIf { it.isNotBlank() }

    var bitrateKbps: Int? = null
    var sampleRateHz: Int? = null

    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, track.contentUri)
        val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
        bitrateKbps = rawBitrate?.toLongOrNull()?.takeIf { it > 0L }?.let { (it / 1000L).toInt() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val rawSampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
            sampleRateHz = rawSampleRate?.toIntOrNull()?.takeIf { it > 0 }
        }
    } catch (_: Throwable) {
        // Safe fallback handled below
    } finally {
        runCatching { retriever.release() }
    }

    // Fallback (and API 26–30 support) using MediaExtractor for sample rate and bitrate
    if (sampleRateHz == null || bitrateKbps == null) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, track.contentUri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    if (sampleRateHz == null && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRateHz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 }
                    }
                    if (bitrateKbps == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        bitrateKbps = (format.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).takeIf { it > 0 }
                    }
                    break
                }
            }
        } catch (_: Throwable) {
            // Keep null so UI displays safe fallback label
        } finally {
            runCatching { extractor.release() }
        }
    }

    AsyncTrackDetails(
        fileName = fileName,
        bitrateKbps = bitrateKbps,
        sampleRateHz = sampleRateHz,
        isLoading = false
    )
}

private fun formatFileSize(bytes: Long, fallback: String): String {
    if (bytes <= 0L) return fallback
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

private fun formatSampleRate(sampleRateHz: Int): String {
    val khz = sampleRateHz / 1000.0
    return if (sampleRateHz % 1000 == 0) {
        String.format(Locale.US, "%.0f kHz", khz)
    } else {
        String.format(Locale.US, "%.1f kHz", khz)
    }
}

private fun formatMimeType(mimeType: String, fallback: String): String {
    val clean = mimeType.trim()
    if (clean.isEmpty()) return fallback
    val friendly = when (clean.lowercase(Locale.US)) {
        "audio/mpeg", "audio/mp3" -> "MP3"
        "audio/mp4", "audio/m4a", "audio/x-m4a" -> "M4A / AAC"
        "audio/aac" -> "AAC"
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/ogg", "application/ogg" -> "OGG"
        "audio/opus" -> "OPUS"
        "audio/wav", "audio/x-wav", "audio/wave" -> "WAV"
        "audio/webm" -> "WEBM"
        "audio/amr" -> "AMR"
        else -> null
    }
    return if (friendly != null) "$friendly ($clean)" else clean
}

private fun formatDateAdded(dateAddedSec: Long, fallback: String): String {
    if (dateAddedSec <= 0L) return fallback
    return runCatching {
        val formatter = SimpleDateFormat("yyyy-MM-dd • HH:mm", Locale.US)
        formatter.format(Date(dateAddedSec * 1000L))
    }.getOrDefault(fallback)
}

private fun ltrIsolate(text: String): String {
    if (text.isEmpty()) return ""
    return "\u2066$text\u2069"
}
