package com.nava.music.data.repository

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.nava.music.data.local.db.MetadataOverrideEntity
import com.nava.music.data.local.db.MusicDao
import com.nava.music.data.local.db.PlaylistEntity
import com.nava.music.data.local.mediastore.MediaStoreScanner
import com.nava.music.data.local.mediastore.RawMediaTrack
import com.nava.music.data.local.prefs.SettingsRepository
import com.nava.music.domain.model.AppSettings
import com.nava.music.domain.model.AudioFolder
import com.nava.music.domain.model.FolderFilterMode
import com.nava.music.domain.model.SmartPlaylistType
import com.nava.music.domain.model.Track
import com.nava.music.domain.model.UserPlaylist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
private data class CachedRawTrack(
    val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val artworkUri: String,
    val durationMs: Long,
    val dateAddedSec: Long,
    val bucketId: String,
    val relativePath: String,
    val folderName: String,
    val sizeBytes: Long,
    val mimeType: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class MusicRepository(
    private val context: Context,
    private val scanner: MediaStoreScanner,
    private val musicDao: MusicDao,
    private val settingsRepository: SettingsRepository,
    applicationScope: CoroutineScope
) {

    companion object {
        private const val FOURTEEN_DAYS_SECONDS = 14L * 24L * 60L * 60L
        private const val ARTWORK_DIR_NAME = "custom_artworks"
        private const val TRACK_CACHE_FILE_NAME = "nava_tracks_cache_v1.json"
        private const val MAX_ARTWORK_DIMENSION = 800
    }

    private val cacheJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private val manualRefreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 2)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val rawTracksFlow: StateFlow<List<RawMediaTrack>> = channelFlow {
        // ۱. لود فوری لیست قبلی از کش دیسک (باز شدن آنی بدون تأخیر)
        val cached = loadTracksFromDiskCache()
        if (cached.isNotEmpty()) {
            send(cached)
        }

        // ۲. اسکن بی‌صدا در پس‌زمینه و آپدیت کش فقط در صورت تغییر
        var lastEmitted = cached
        merge(
            scanner.observeMediaStoreChanges(),
            manualRefreshTrigger
        )
            .onStart { emit(Unit) }
            .collectLatest {
                _isRefreshing.value = true
                try {
                    val scanned = scanner.scanAudioFiles()
                    if (scanned != lastEmitted || lastEmitted.isEmpty()) {
                        send(scanned)
                        lastEmitted = scanned
                        saveTracksToDiskCache(scanned)
                    }
                } finally {
                    _isRefreshing.value = false
                }
            }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val allDeviceFolders: StateFlow<List<AudioFolder>> = combine(
        rawTracksFlow,
        settingsRepository.settingsFlow
    ) { rawTracks, settings ->
        val selected = settings.selectedFolderPaths
        rawTracks
            .groupBy { it.relativePath }
            .map { (path, groupTracks) ->
                val sample = groupTracks.first()
                AudioFolder(
                    bucketId = sample.bucketId,
                    relativePath = path,
                    displayName = sample.folderName,
                    trackCount = groupTracks.size,
                    isSelectedInFilter = selected.any { it.equals(path, ignoreCase = true) },
                    coverArtworkUri = sample.artworkUri
                )
            }
            .sortedWith(compareByDescending<AudioFolder> { it.trackCount }.thenBy { it.displayName.lowercase() })
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val tracks: StateFlow<List<Track>> = combine(
        rawTracksFlow,
        musicDao.observeAllMetadataOverrides(),
        musicDao.observeFavoriteTrackIds(),
        musicDao.observeAllTrackStats(),
        settingsRepository.settingsFlow
    ) { rawTracks, overrides, favoriteIds, stats, settings ->
        val overrideMap = overrides.associateBy { it.trackId }
        val favoriteSet = favoriteIds.toHashSet()
        val statsMap = stats.associateBy { it.trackId }
        val minDurationMs = settings.minDurationSeconds.toLong() * 1000L

        rawTracks
            .asSequence()
            .filter { raw -> raw.durationMs >= minDurationMs }
            .filter { raw -> passesFolderFilter(raw.relativePath, settings) }
            .map { raw ->
                val override = overrideMap[raw.id]
                val stat = statsMap[raw.id]
                val validCustomArt = override?.customArtworkPath?.takeIf { path ->
                    path.isNotBlank() && File(path).exists()
                }
                val finalTitle = override?.customTitle?.takeIf { it.isNotBlank() } ?: raw.title
                val finalArtist = override?.customArtist?.takeIf { it.isNotBlank() } ?: raw.artist
                val finalAlbum = override?.customAlbum?.takeIf { it.isNotBlank() } ?: raw.album
                val hasCustom = override != null && (
                    !override.customTitle.isNullOrBlank() ||
                        !override.customArtist.isNullOrBlank() ||
                        !override.customAlbum.isNullOrBlank() ||
                        validCustomArt != null
                    )

                Track(
                    id = raw.id,
                    contentUri = raw.contentUri,
                    originalTitle = raw.title,
                    originalArtist = raw.artist,
                    originalAlbum = raw.album,
                    title = finalTitle,
                    artist = finalArtist,
                    album = finalAlbum,
                    albumId = raw.albumId,
                    artworkUri = raw.artworkUri,
                    customArtworkPath = validCustomArt,
                    hasCustomMetadata = hasCustom,
                    durationMs = raw.durationMs,
                    dateAddedSec = raw.dateAddedSec,
                    bucketId = raw.bucketId,
                    relativePath = raw.relativePath,
                    folderName = raw.folderName,
                    sizeBytes = raw.sizeBytes,
                    mimeType = raw.mimeType,
                    isFavorite = favoriteSet.contains(raw.id),
                    playCount = stat?.playCount ?: 0,
                    lastPlayedAt = stat?.lastPlayedAt ?: 0L
                )
            }
            .sortedBy { it.title.lowercase() }
            .toList()
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val visibleFolders: StateFlow<List<AudioFolder>> = tracks
        .map { visibleTracks ->
            visibleTracks
                .groupBy { it.relativePath }
                .map { (path, groupTracks) ->
                    val sample = groupTracks.first()
                    val artSample = groupTracks.firstOrNull { !it.customArtworkPath.isNullOrBlank() } ?: sample
                    AudioFolder(
                        bucketId = sample.bucketId,
                        relativePath = path,
                        displayName = sample.folderName,
                        trackCount = groupTracks.size,
                        isSelectedInFilter = false,
                        coverArtworkUri = artSample.artworkUri,
                        coverCustomArtworkPath = artSample.customArtworkPath
                    )
                }
                .sortedBy { it.displayName.lowercase() }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val favoriteTracks: StateFlow<List<Track>> = combine(
        tracks,
        musicDao.observeFavoriteTrackIds()
    ) { allTracks, favoriteIds ->
        val byId = allTracks.associateBy { it.id }
        favoriteIds.mapNotNull { byId[it] }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val userPlaylists: StateFlow<List<UserPlaylist>> = combine(
        musicDao.observePlaylistsWithCounts(),
        tracks
    ) { rows, visibleTracks ->
        val visibleIds = visibleTracks.mapTo(HashSet()) { it.id }
        val crossRefs = musicDao.getAllPlaylistCrossRefsSnapshot()
        val countByPlaylist = crossRefs
            .filter { visibleIds.contains(it.trackId) }
            .groupingBy { it.playlistId }
            .eachCount()

        rows.map { row ->
            UserPlaylist(
                id = row.id,
                name = row.name,
                trackCount = countByPlaylist[row.id] ?: 0,
                createdAt = row.createdAt
            )
        }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    /**
     * بازیابی سریع لیست آهنگ‌ها برای سرویس پس‌زمینه (هنگام زدن دکمه Play از روی نوتیفیکیشن یا بلوتوث)
     */
    suspend fun getTracksSnapshotForService(): List<Track> {
        val current = tracks.value
        if (current.isNotEmpty()) return current
        val awaited = withTimeoutOrNull(2_500L) {
            tracks.first { it.isNotEmpty() }
        }
        if (!awaited.isNullOrEmpty()) return awaited
        val scanned = scanner.scanAudioFiles()
        return scanned.map { raw ->
            Track(
                id = raw.id,
                contentUri = raw.contentUri,
                originalTitle = raw.title,
                originalArtist = raw.artist,
                originalAlbum = raw.album,
                title = raw.title,
                artist = raw.artist,
                album = raw.album,
                albumId = raw.albumId,
                artworkUri = raw.artworkUri,
                customArtworkPath = null,
                hasCustomMetadata = false,
                durationMs = raw.durationMs,
                dateAddedSec = raw.dateAddedSec,
                bucketId = raw.bucketId,
                relativePath = raw.relativePath,
                folderName = raw.folderName,
                sizeBytes = raw.sizeBytes,
                mimeType = raw.mimeType
            )
        }
    }

    fun refreshLibrary() {
        manualRefreshTrigger.tryEmit(Unit)
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> = combine(
        tracks,
        musicDao.observeTrackIdsForPlaylist(playlistId)
    ) { visibleTracks, orderedIds ->
        val byId = visibleTracks.associateBy { it.id }
        orderedIds.mapNotNull { byId[it] }
    }.flowOn(Dispatchers.Default)

    fun observeFolderTracks(relativePath: String): Flow<List<Track>> = tracks
        .map { visibleTracks ->
            visibleTracks.filter { it.relativePath.equals(relativePath, ignoreCase = true) }
        }
        .flowOn(Dispatchers.Default)

    fun observeSmartPlaylistTracks(type: SmartPlaylistType): Flow<List<Track>> = tracks
        .map { visibleTracks ->
            when (type) {
                SmartPlaylistType.MOST_PLAYED -> {
                    visibleTracks
                        .filter { it.playCount > 0 }
                        .sortedWith(
                            compareByDescending<Track> { it.playCount }
                                .thenByDescending { it.lastPlayedAt }
                        )
                }

                SmartPlaylistType.RECENTLY_ADDED -> {
                    visibleTracks.sortedByDescending { it.dateAddedSec }
                }

                SmartPlaylistType.RECENTLY_PLAYED -> {
                    visibleTracks
                        .filter { it.lastPlayedAt > 0L }
                        .sortedByDescending { it.lastPlayedAt }
                }

                SmartPlaylistType.FORGOTTEN -> {
                    val nowSec = System.currentTimeMillis() / 1000L
                    val cutoffSec = nowSec - FOURTEEN_DAYS_SECONDS
                    visibleTracks
                        .filter { it.dateAddedSec in 1L..cutoffSec }
                        .sortedWith(
                            compareBy<Track> { it.playCount > 0 }
                                .thenBy { it.lastPlayedAt }
                                .thenBy { it.dateAddedSec }
                        )
                }
            }
        }
        .flowOn(Dispatchers.Default)

    fun searchTracks(query: String): Flow<List<Track>> = tracks
        .map { visibleTracks ->
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                emptyList()
            } else {
                visibleTracks.filter { track ->
                    track.title.contains(trimmed, ignoreCase = true) ||
                        track.artist.contains(trimmed, ignoreCase = true) ||
                        track.album.contains(trimmed, ignoreCase = true) ||
                        track.folderName.contains(trimmed, ignoreCase = true)
                }
            }
        }
        .flowOn(Dispatchers.Default)

    // ==================== Disk Cache ====================

    private fun loadTracksFromDiskCache(): List<RawMediaTrack> {
        return try {
            val file = File(context.cacheDir, TRACK_CACHE_FILE_NAME)
            if (!file.exists()) return emptyList()
            val text = file.readText(Charsets.UTF_8)
            if (text.isBlank()) return emptyList()
            val decoded = cacheJson.decodeFromString<List<CachedRawTrack>>(text)
            decoded.map { c ->
                RawMediaTrack(
                    id = c.id,
                    contentUri = Uri.parse(c.contentUri),
                    title = c.title,
                    artist = c.artist,
                    album = c.album,
                    albumId = c.albumId,
                    artworkUri = Uri.parse(c.artworkUri),
                    durationMs = c.durationMs,
                    dateAddedSec = c.dateAddedSec,
                    bucketId = c.bucketId,
                    relativePath = c.relativePath,
                    folderName = c.folderName,
                    sizeBytes = c.sizeBytes,
                    mimeType = c.mimeType
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveTracksToDiskCache(tracks: List<RawMediaTrack>) {
        try {
            val dto = tracks.map { t ->
                CachedRawTrack(
                    id = t.id,
                    contentUri = t.contentUri.toString(),
                    title = t.title,
                    artist = t.artist,
                    album = t.album,
                    albumId = t.albumId,
                    artworkUri = t.artworkUri.toString(),
                    durationMs = t.durationMs,
                    dateAddedSec = t.dateAddedSec,
                    bucketId = t.bucketId,
                    relativePath = t.relativePath,
                    folderName = t.folderName,
                    sizeBytes = t.sizeBytes,
                    mimeType = t.mimeType
                )
            }
            val tmpFile = File(context.cacheDir, "$TRACK_CACHE_FILE_NAME.tmp")
            val finalFile = File(context.cacheDir, TRACK_CACHE_FILE_NAME)
            tmpFile.writeText(cacheJson.encodeToString(dto), Charsets.UTF_8)
            if (finalFile.exists()) finalFile.delete()
            tmpFile.renameTo(finalFile)
        } catch (_: Throwable) {
        }
    }

    // ==================== Folder Filter Matching ====================

    private fun passesFolderFilter(trackRelativePath: String, settings: AppSettings): Boolean {
        val selected = settings.selectedFolderPaths
        val normalizedTrack = MediaStoreScanner.normalizeFolderPath(trackRelativePath)

        return when (settings.folderFilterMode) {
            FolderFilterMode.BLACKLIST -> {
                if (selected.isEmpty()) true
                else selected.none { blockedPath -> isSameOrSubfolder(normalizedTrack, blockedPath) }
            }

            FolderFilterMode.WHITELIST -> {
                if (selected.isEmpty()) false
                else selected.any { allowedPath -> isSameOrSubfolder(normalizedTrack, allowedPath) }
            }
        }
    }

    private fun isSameOrSubfolder(trackPath: String, selectedFolderPath: String): Boolean {
        val normalizedSelected = MediaStoreScanner.normalizeFolderPath(selectedFolderPath)
        if (normalizedSelected.isEmpty()) {
            return trackPath.isEmpty()
        }
        return trackPath.equals(normalizedSelected, ignoreCase = true) ||
            trackPath.startsWith(normalizedSelected, ignoreCase = true)
    }

    // ==================== Playlists, Favorites & Stats ====================

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Playlist name cannot be empty" }
        musicDao.insertPlaylist(PlaylistEntity(name = trimmed))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            musicDao.renamePlaylist(playlistId, trimmed)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        musicDao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) = withContext(Dispatchers.IO) {
        musicDao.addTrackToPlaylistEnd(playlistId, trackId)
    }

    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) = withContext(Dispatchers.IO) {
        trackIds.distinct().forEach { id ->
            musicDao.addTrackToPlaylistEnd(playlistId, id)
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) = withContext(Dispatchers.IO) {
        musicDao.removeTrackFromPlaylist(playlistId, trackId)
    }

    suspend fun toggleFavorite(trackId: Long): Boolean = withContext(Dispatchers.IO) {
        musicDao.toggleFavorite(trackId)
    }

    suspend fun recordQualifiedPlay(trackId: Long) = withContext(Dispatchers.IO) {
        musicDao.recordQualifiedPlay(trackId)
    }

    // ==================== Device File Deletion (Scoped Storage Safe) ====================

    fun createMediaStoreDeleteIntentSender(trackIds: List<Long>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || trackIds.isEmpty()) return null
        return try {
            val uris = trackIds.map { id ->
                ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            }
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun deleteTracksLegacy(trackIds: List<Long>): Int = withContext(Dispatchers.IO) {
        var deletedCount = 0
        for (id in trackIds) {
            try {
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                if (context.contentResolver.delete(uri, null, null) > 0) {
                    deletedCount++
                }
            } catch (_: Throwable) {
            }
        }
        deletedCount
    }

    suspend fun cleanupAfterDeviceDelete(trackIds: List<Long>) = withContext(Dispatchers.IO) {
        for (id in trackIds) {
            val existingOverride = musicDao.getMetadataOverride(id)
            deleteFileSafely(existingOverride?.customArtworkPath)
            musicDao.purgeTrackData(id)
        }
        refreshLibrary()
    }

    // ==================== Hybrid Metadata & Artwork Editor ====================

    suspend fun saveMetadataOverride(
        trackId: Long,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        pickedArtworkUri: Uri?,
        removeCustomArtwork: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = musicDao.getMetadataOverride(trackId)
            var finalArtworkPath = existing?.customArtworkPath

            if (removeCustomArtwork) {
                deleteFileSafely(finalArtworkPath)
                finalArtworkPath = null
            } else if (pickedArtworkUri != null) {
                val savedPath = saveOptimizedArtwork(trackId, pickedArtworkUri)
                if (savedPath != null) {
                    if (finalArtworkPath != null && finalArtworkPath != savedPath) {
                        deleteFileSafely(finalArtworkPath)
                    }
                    finalArtworkPath = savedPath
                }
            }

            val overrideEntity = MetadataOverrideEntity(
                trackId = trackId,
                customTitle = newTitle.trim().ifBlank { null },
                customArtist = newArtist.trim().ifBlank { null },
                customAlbum = newAlbum.trim().ifBlank { null },
                customArtworkPath = finalArtworkPath,
                updatedAt = System.currentTimeMillis()
            )
            musicDao.upsertMetadataOverride(overrideEntity)
        }
    }

    suspend fun resetMetadataOverride(trackId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = musicDao.getMetadataOverride(trackId)
            deleteFileSafely(existing?.customArtworkPath)
            musicDao.deleteMetadataOverride(trackId)
        }
    }

    fun createMediaStoreWriteIntentSender(trackId: Long): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val uri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                trackId
            )
            MediaStore.createWriteRequest(context.contentResolver, listOf(uri)).intentSender
        } catch (_: Exception) {
            null
        }
    }

    suspend fun updateMediaStoreMetadata(
        trackId: Long,
        title: String,
        artist: String,
        album: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val uri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                trackId
            )
            val values = ContentValues().apply {
                if (title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, title.trim())
                if (artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, artist.trim())
                if (album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, album.trim())
            }
            val updated = context.contentResolver.update(uri, values, null, null)
            updated > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun saveOptimizedArtwork(trackId: Long, sourceUri: Uri): String? {
        val artworkDir = File(context.filesDir, ARTWORK_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        val srcWidth = boundsOptions.outWidth
        val srcHeight = boundsOptions.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) return null

        var inSampleSize = 1
        while (srcWidth / inSampleSize > MAX_ARTWORK_DIMENSION * 2 ||
            srcHeight / inSampleSize > MAX_ARTWORK_DIMENSION * 2
        ) {
            inSampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val maxSide = maxOf(decoded.width, decoded.height)
        val finalBitmap = if (maxSide > MAX_ARTWORK_DIMENSION) {
            val scale = MAX_ARTWORK_DIMENSION.toFloat() / maxSide.toFloat()
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val outFile = File(artworkDir, "art_${trackId}_${System.currentTimeMillis()}.jpg")
        return try {
            FileOutputStream(outFile).use { fos ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                fos.flush()
            }
            outFile.absolutePath
        } catch (_: Exception) {
            outFile.delete()
            null
        } finally {
            finalBitmap.recycle()
        }
    }

    private fun deleteFileSafely(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }
}
