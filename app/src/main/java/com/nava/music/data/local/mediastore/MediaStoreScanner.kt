package com.nava.music.data.local.mediastore

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File

data class RawMediaTrack(
    val id: Long,
    val contentUri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val artworkUri: Uri,
    val durationMs: Long,
    val dateAddedSec: Long,
    val bucketId: String,
    val relativePath: String,
    val folderName: String,
    val sizeBytes: Long,
    val mimeType: String
)

class MediaStoreScanner(private val context: Context) {

    companion object {
        private val ALBUM_ART_BASE_URI: Uri = Uri.parse("content://media/external/audio/albumart")

        fun normalizeFolderPath(rawPath: String?): String {
            if (rawPath.isNullOrBlank()) return ""
            val cleaned = rawPath
                .replace('\\', '/')
                .trim()
                .trimStart('/')
            if (cleaned.isEmpty()) return ""
            return if (cleaned.endsWith('/')) cleaned else "$cleaned/"
        }

        fun extractFolderDisplayName(normalizedPath: String, fallbackBucketName: String?): String {
            if (!fallbackBucketName.isNullOrBlank()) {
                return fallbackBucketName.trim()
            }
            val trimmed = normalizedPath.trimEnd('/')
            if (trimmed.isEmpty()) return "Internal Storage"
            return trimmed.substringAfterLast('/').ifBlank { "Internal Storage" }
        }
    }

    fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun observeMediaStoreChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer
        )
        // Emit initial scan trigger
        trySend(Unit)

        awaitClose {
            resolver.unregisterContentObserver(observer)
        }
    }
        .conflate()
        .flowOn(Dispatchers.IO)

    suspend fun scanAudioFiles(): List<RawMediaTrack> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) return@withContext emptyList()

        val tracks = mutableListOf<RawMediaTrack>()
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.BUCKET_ID)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val selection = buildString {
            append("${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 0")
        }
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        try {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)

                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val bucketIdCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_ID)
                } else -1
                val bucketNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val sizeBytes = cursor.getLong(sizeCol)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val mimeType = cursor.getString(mimeCol) ?: "audio/*"

                    // Skip zero-byte ghost entries or non-audio entries
                    if (sizeBytes <= 0L) continue
                    if (!mimeType.startsWith("audio/") && !mimeType.contains("ogg")) continue

                    val displayName = if (displayNameCol >= 0) {
                        cursor.getString(displayNameCol)?.substringBeforeLast('.')
                    } else null

                    val rawTitle = cursor.getString(titleCol)?.trim().orEmpty()
                    val title = rawTitle.ifBlank { displayName?.ifBlank { "Unknown Track" } ?: "Unknown Track" }

                    val rawArtist = cursor.getString(artistCol)?.trim().orEmpty()
                    val artist = if (rawArtist.isBlank() || rawArtist.equals("<unknown>", ignoreCase = true)) {
                        "Unknown Artist"
                    } else rawArtist

                    val rawAlbum = cursor.getString(albumCol)?.trim().orEmpty()
                    val album = if (rawAlbum.isBlank() || rawAlbum.equals("<unknown>", ignoreCase = true)) {
                        "Unknown Album"
                    } else rawAlbum

                    val albumId = cursor.getLong(albumIdCol)
                    val dateAddedSec = cursor.getLong(dateAddedCol)

                    val normalizedPath: String
                    val bucketId: String
                    val folderName: String

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        normalizedPath = normalizeFolderPath(
                            if (relPathCol >= 0) cursor.getString(relPathCol) else null
                        )
                        val rawBucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) else null
                        bucketId = rawBucketId?.ifBlank { normalizedPath.hashCode().toString() }
                            ?: normalizedPath.hashCode().toString()
                        val rawBucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) else null
                        folderName = extractFolderDisplayName(normalizedPath, rawBucketName)
                    } else {
                        val filePath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                        val parentFile = if (filePath.isNotBlank()) File(filePath).parentFile else null
                        val stripped = stripStoragePrefix(parentFile?.absolutePath.orEmpty())
                        normalizedPath = normalizeFolderPath(stripped)
                        bucketId = (parentFile?.absolutePath ?: normalizedPath).lowercase().hashCode().toString()
                        folderName = extractFolderDisplayName(normalizedPath, parentFile?.name)
                    }

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val artworkUri = ContentUris.withAppendedId(ALBUM_ART_BASE_URI, albumId)

                    tracks.add(
                        RawMediaTrack(
                            id = id,
                            contentUri = contentUri,
                            title = title,
                            artist = artist,
                            album = album,
                            albumId = albumId,
                            artworkUri = artworkUri,
                            durationMs = durationMs,
                            dateAddedSec = dateAddedSec,
                            bucketId = bucketId,
                            relativePath = normalizedPath,
                            folderName = folderName,
                            sizeBytes = sizeBytes,
                            mimeType = mimeType
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: Exception) {
            return@withContext tracks
        }

        tracks
    }

    private fun stripStoragePrefix(absolutePath: String): String {
        val normalized = absolutePath.replace('\\', '/')
        val knownPrefixes = listOf(
            "/storage/emulated/0/",
            "/storage/emulated/0",
            "/sdcard/",
            "/sdcard"
        )
        for (prefix in knownPrefixes) {
            if (normalized.startsWith(prefix)) {
                return normalized.removePrefix(prefix)
            }
        }
        // Handle SD card mount path like /storage/XXXX-XXXX/Music
        val sdRegex = Regex("^/storage/[^/]+/?")
        return normalized.replaceFirst(sdRegex, "")
    }
}
