package com.nava.music.ui.screens

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nava.music.domain.model.Track
import com.nava.music.ui.components.TrackArtworkImage
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.viewmodel.MainViewModel

@Composable
fun MetadataEditorDialog(
    track: Track,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var pickedArtworkUri by remember(track.id) { mutableStateOf<Uri?>(null) }
    var removeCustomArtwork by remember(track.id) { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedArtworkUri = uri
            removeCustomArtwork = false
        }
    }

    val mediaStoreWriteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        val trimmedAlbum = album.trim()

        viewModel.saveMetadataOverride(
            trackId = track.id,
            newTitle = trimmedTitle,
            newArtist = trimmedArtist,
            newAlbum = trimmedAlbum,
            pickedArtworkUri = pickedArtworkUri,
            removeCustomArtwork = removeCustomArtwork
        )

        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.persistToMediaStoreAfterApproval(
                trackId = track.id,
                title = trimmedTitle,
                artist = trimmedArtist,
                album = trimmedAlbum
            )
        } else {
            viewModel.emitMessage(strings.mediaStoreWriteDenied)
        }
        onDismiss()
    }

    val hasAnyCustomArtwork = pickedArtworkUri != null ||
        (!removeCustomArtwork && !track.customArtworkPath.isNullOrBlank())

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text(
                    text = strings.editorTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Live Artwork Preview + Cover Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val previewShape = RoundedCornerShape(18.dp)
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .shadow(6.dp, previewShape)
                            .clip(previewShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            pickedArtworkUri != null -> {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(pickedArtworkUri)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = bidiSafeText(title),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            removeCustomArtwork -> {
                                TrackArtworkImage(
                                    track = track.copy(customArtworkPath = null),
                                    cornerRadius = 18.dp,
                                    shadowElevation = 0.dp,
                                    iconSize = 36.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            else -> {
                                TrackArtworkImage(
                                    track = track,
                                    cornerRadius = 18.dp,
                                    shadowElevation = 0.dp,
                                    iconSize = 36.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                imagePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.changeCover,
                                maxLines = 1
                            )
                        }

                        if (hasAnyCustomArtwork) {
                            OutlinedButton(
                                onClick = {
                                    pickedArtworkUri = null
                                    removeCustomArtwork = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.removeCustomCover,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Editable Tag Fields
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(strings.fieldTrackTitle) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text(strings.fieldArtist) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text(strings.fieldAlbum) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Persist to Original File (MediaStore) Button
                OutlinedButton(
                    onClick = {
                        val trimmedTitle = title.trim()
                        val trimmedArtist = artist.trim()
                        val trimmedAlbum = album.trim()

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val intentSender = viewModel.createMediaStoreWriteIntentSender(track.id)
                            if (intentSender != null) {
                                mediaStoreWriteLauncher.launch(
                                    IntentSenderRequest.Builder(intentSender).build()
                                )
                            } else {
                                viewModel.saveMetadataOverride(
                                    trackId = track.id,
                                    newTitle = trimmedTitle,
                                    newArtist = trimmedArtist,
                                    newAlbum = trimmedAlbum,
                                    pickedArtworkUri = pickedArtworkUri,
                                    removeCustomArtwork = removeCustomArtwork
                                )
                                viewModel.emitMessage(strings.mediaStoreWriteDenied)
                                onDismiss()
                            }
                        } else {
                            viewModel.saveMetadataOverride(
                                trackId = track.id,
                                newTitle = trimmedTitle,
                                newArtist = trimmedArtist,
                                newAlbum = trimmedAlbum,
                                pickedArtworkUri = pickedArtworkUri,
                                removeCustomArtwork = removeCustomArtwork
                            )
                            viewModel.persistToMediaStoreAfterApproval(
                                trackId = track.id,
                                title = trimmedTitle,
                                artist = trimmedArtist,
                                album = trimmedAlbum
                            )
                            onDismiss()
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.writeToAudioFile)
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Reset to Original File Info Button
                TextButton(
                    onClick = {
                        viewModel.resetMetadataOverride(track.id)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.resetToOriginal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // Cancel & Save Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(strings.cancel)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            viewModel.saveMetadataOverride(
                                trackId = track.id,
                                newTitle = title.trim(),
                                newArtist = artist.trim(),
                                newAlbum = album.trim(),
                                pickedArtworkUri = pickedArtworkUri,
                                removeCustomArtwork = removeCustomArtwork
                            )
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(strings.save)
                    }
                }
            }
        }
    }
}
