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
import com.nava.music.data.local.db.HiddenTrackEntity
import com.nava.music.data.local.db.MetadataOverrideEntity
import com.nava.music.data.local.db.MusicDao
import com.nava.music.data.local.db.PlaylistEntity
import com.nava.music.data.local.db.TrackStatsEntity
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private data class LibrarySnapshotBundle(
    val rawTracks: List<RawMediaTrack>?,
    val overrides: List<MetadataOverrideEntity>,
    val favoriteIds: List<Long>,
    val stats: List<TrackStatsEntity>,
    val hiddenIds: List<Long>
)

@OptIn(ExperimentalCoroutinesApi::class)
class MusicRepository(
    private val context: Context,
    private val scanner: MediaStoreScanner,
    private val musicDao: MusicDao,
    private val settingsRepository: SettingsRepository,
    private val applicationScope: CoroutineScope
) {

    companion object {
        private const val FOURTEEN_DAYS_SECONDS = 14L * 24L * 60L * 60L
        private const val ARTWORK_DIR_NAME = "custom_artworks"
        private const val FAST_CACHE_FILE_NAME = "nava_tracks_fast_v2.bin"
        private const val FAST_CACHE_MAGIC = 0x4E415641
        private const val FAST_CACHE_VERSION = 2
        private const val MAX_ARTWORK_DIMENSION = 800
    }

    // خواندن فوری لیست نهایی آهنگ‌ها در ~۵ میلی‌ثانیه قبل از رسم اولین فریم UI
    private val initialCachedTracks: List<Track> = loadFinalTracksBinaryCache()

    private val manualRefreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 2)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _hasCompletedInitialLoad = MutableStateFlow(initialCachedTracks.isNotEmpty())
    val hasCompletedInitialLoad: StateFlow<Boolean> = _hasCompletedInitialLoad.asStateFlow()

    // مقدار اولیه null است تا هرگز کش اولیه را با لیست خالی بازنویسی نکند!
    private val rawTracksFlow: StateFlow<List<RawMediaTrack>?> = channelFlow<List<RawMediaTrack>?> {
        var lastEmitted: List<RawMediaTrack>? = null
        merge(
            scanner.observeMediaStoreChanges(),
            manualRefreshTrigger
        )
            .onStart { emit(Unit) }
            .collectLatest {
                val hadTracks = initialCachedTracks.isNotEmpty() || !lastEmitted.isNullOrEmpty()
                if (!hadTracks) _isRefreshing.value = true
                try {
                    val scanned = scanner.scanAudioFiles()
                    if (lastEmitted == null || scanned != lastEmitted) {
                        send(scanned)
                        lastEmitted = scanned
                    }
                    _hasCompletedInitialLoad.value = true
                } finally {
                    _isRefreshing.value = false
                }
            }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    private val libraryBundleFlow: Flow<LibrarySnapshotBundle> = combine(
        rawTracksFlow,
        musicDao.observeAllMetadataOverrides(),
        musicDao.observeFavoriteTrackIds(),
        musicDao.observeAllTrackStats(),
        musicDao.observeHiddenTrackIds()
    ) { rawTracks, overrides, favoriteIds, stats, hiddenIds ->
        LibrarySnapshotBundle(
            rawTracks = rawTracks,
            overrides = overrides,
            favoriteIds = favoriteIds,
            stats = stats,
            hiddenIds = hiddenIds
        )
    }

    val allDeviceFolders: StateFlow<List<AudioFolder>> = combine(
        rawTracksFlow,
        settingsRepository.settingsFlow
    ) { rawTracks, settings ->
        if (rawTracks == null) return@combine buildFoldersFromTracks(initialCachedTracks, settings.selectedFolderPaths)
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
            initialValue = buildFoldersFromTracks(initialCachedTracks, emptySet())
        )

    val tracks: StateFlow<List<Track>> = combine(
        libraryBundleFlow,
        settingsRepository.settingsFlow
    ) { bundle, settings ->
        val rawTracks = bundle.rawTracks
        if (rawTracks == null) {
            val hiddenSet = bundle.hiddenIds.toHashSet()
            return@combine if (hiddenSet.isEmpty()) initialCachedTracks
            else initialCachedTracks.filterNot { it.id in hiddenSet }
        }

        val overrideMap = bundle.overrides.associateBy { it.trackId }
        val favoriteSet = bundle.favoriteIds.toHashSet()
        val statsMap = bundle.stats.associateBy { it.trackId }
        val hiddenSet = bundle.hiddenIds.toHashSet()
        val minDurationMs = settings.minDurationSeconds.toLong() * 1000L

        rawTracks
            .asSequence()
            .filter { raw -> raw.id !in hiddenSet }
            .filter { raw -> raw.durationMs >= minDurationMs }
            .filter { raw -> passesFolderFilter(raw.relativePath, settings) }
            .map { raw -> mapRawToTrack(raw, overrideMap, favoriteSet, statsMap) }
            .sortedBy { it.title.lowercase() }
            .toList()
    }
        .onEach { finalList ->
            if (rawTracksFlow.value != null) {
                applicationScope.launch(Dispatchers.IO) {
                    saveFinalTracksBinaryCache(finalList)
                }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = initialCachedTracks
        )

    val hiddenTracks: StateFlow<List<Track>> = libraryBundleFlow
        .map { bundle ->
            val rawTracks = bundle.rawTracks ?: return@map emptyList()
            if (bundle.hiddenIds.isEmpty()) return@map emptyList()
            val overrideMap = bundle.overrides.associateBy { it.trackId }
            val favoriteSet = bundle.favoriteIds.toHashSet()
            val statsMap = bundle.stats.associateBy { it.trackId }
            val rawById = rawTracks.associateBy { it.id }

            bundle.hiddenIds.mapNotNull { id ->
                rawById[id]?.let { raw -> mapRawToTrack(raw, overrideMap, favoriteSet, statsMap) }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private fun mapRawToTrack(
        raw: RawMediaTrack,
        overrideMap: Map<Long, MetadataOverrideEntity>,
        favoriteSet: Set<Long>,
        statsMap: Map<Long, TrackStatsEntity>
    ): Track {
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

        return Track(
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

    val visibleFolders: StateFlow<List<AudioFolder>> = tracks
        .map { visibleTracks -> buildFoldersFromTracks(visibleTracks, emptySet()) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = buildFoldersFromTracks(initialCachedTracks, emptySet())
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

    private fun buildFoldersFromTracks(
        list: List<Track>,
        selectedPaths: Set<String>
    ): List<AudioFolder> {
        if (list.isEmpty()) return emptyList()
        return list
            .groupBy { it.relativePath }
            .map { (path, groupTracks) ->
                val sample = groupTracks.first()
                val artSample = groupTracks.firstOrNull { !it.customArtworkPath.isNullOrBlank() } ?: sample
                AudioFolder(
                    bucketId = sample.bucketId,
                    relativePath = path,
                    displayName = sample.folderName,
                    trackCount = groupTracks.size,
                    isSelectedInFilter = selectedPaths.any { it.equals(path, ignoreCase = true) },
                    coverArtworkUri = artSample.artworkUri,
                    coverCustomArtworkPath = artSample.customArtworkPath
                )
            }
            .sortedBy { it.displayName.lowercase() }
    }

    suspend fun getTracksSnapshotForService(): List<Track> {
        val current = tracks.value
        if (current.isNotEmpty()) return current
        val awaited = withTimeoutOrNull(2_500L) {
            tracks.first { it.isNotEmpty() }
        }
        if (!awaited.isNullOrEmpty()) return awaited
        val scanned = withContext(Dispatchers.IO) { scanner.scanAudioFiles() }
        val hiddenSet = withContext(Dispatchers.IO) {
            musicDao.getAllHiddenTracksSnapshot().mapTo(HashSet()) { it.trackId }
        }
        return scanned
            .filterNot { it.id in hiddenSet }
            .map { raw ->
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

    suspend fun getFavoriteTracksSnapshot(allTracks: List<Track>): List<Track> = withContext(Dispatchers.IO) {
        val favIds = musicDao.getAllFavoritesSnapshot().map { it.trackId }
        val byId = allTracks.associateBy { it.id }
        favIds.mapNotNull { byId[it] }
    }

    suspend fun getPlaylistTracksSnapshot(playlistId: Long, allTracks: List<Track>): List<Track> =
        withContext(Dispatchers.IO) {
            val orderedIds = musicDao.observeTrackIdsForPlaylist(playlistId).first()
            val byId = allTracks.associateBy { it.id }
            orderedIds.mapNotNull { byId[it] }
        }

    suspend fun getHiddenTracksSnapshot(): List<Track> = withContext(Dispatchers.IO) {
        val current = hiddenTracks.value
        if (current.isNotEmpty()) return@withContext current
        val hiddenIds = musicDao.getAllHiddenTracksSnapshot().map { it.trackId }
        if (hiddenIds.isEmpty()) return@withContext emptyList()
        val rawTracks = rawTracksFlow.value ?: scanner.scanAudioFiles()
        val overrides = musicDao.getAllMetadataOverridesSnapshot().associateBy { it.trackId }
        val favorites = musicDao.getAllFavoritesSnapshot().mapTo(HashSet()) { it.trackId }
        val stats = musicDao.getAllTrackStatsSnapshot().associateBy { it.trackId }
        val rawById = rawTracks.associateBy { it.id }
        hiddenIds.mapNotNull { id -> rawById[id]?.let { mapRawToTrack(it, overrides, favorites, stats) } }
    }

    fun refreshLibrary() {
        _isRefreshing.value = true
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

    // ==================== Ultra-Fast Binary Cache (~5ms cold load) ====================

    private fun loadFinalTracksBinaryCache(): List<Track> {
        val file = File(context.cacheDir, FAST_CACHE_FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file), 32 * 1024)).use { input ->
                val magic = input.readInt()
                val version = input.readInt()
                if (magic != FAST_CACHE_MAGIC || version != FAST_CACHE_VERSION) return emptyList()
                val count = input.readInt().coerceIn(0, 100_000)
                val list = ArrayList<Track>(count)
                for (i in 0 until count) {
                    val id = input.readLong()
                    val contentUri = Uri.parse(input.readUTF())
                    val originalTitle = input.readUTF()
                    val originalArtist = input.readUTF()
                    val originalAlbum = input.readUTF()
                    val title = input.readUTF()
                    val artist = input.readUTF()
                    val album = input.readUTF()
                    val albumId = input.readLong()
                    val artworkUri = Uri.parse(input.readUTF())
                    val customArt = input.readUTF().ifBlank { null }
                    val hasCustom = input.readBoolean()
                    val durationMs = input.readLong()
                    val dateAddedSec = input.readLong()
                    val bucketId = input.readUTF()
                    val relativePath = input.readUTF()
                    val folderName = input.readUTF()
                    val sizeBytes = input.readLong()
                    val mimeType = input.readUTF()
                    val isFavorite = input.readBoolean()
                    val playCount = input.readInt()
                    val lastPlayedAt = input.readLong()

                    list.add(
                        Track(
                            id = id,
                            contentUri = contentUri,
                            originalTitle = originalTitle,
                            originalArtist = originalArtist,
                            originalAlbum = originalAlbum,
                            title = title,
                            artist = artist,
                            album = album,
                            albumId = albumId,
                            artworkUri = artworkUri,
                            customArtworkPath = customArt,
                            hasCustomMetadata = hasCustom,
                            durationMs = durationMs,
                            dateAddedSec = dateAddedSec,
                            bucketId = bucketId,
                            relativePath = relativePath,
                            folderName = folderName,
                            sizeBytes = sizeBytes,
                            mimeType = mimeType,
                            isFavorite = isFavorite,
                            playCount = playCount,
                            lastPlayedAt = lastPlayedAt
                        )
                    )
                }
                list
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    private fun saveFinalTracksBinaryCache(tracks: List<Track>) {
        try {
            val tmpFile = File(context.cacheDir, "$FAST_CACHE_FILE_NAME.tmp")
            val finalFile = File(context.cacheDir, FAST_CACHE_FILE_NAME)
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmpFile), 32 * 1024)).use { out ->
                out.writeInt(FAST_CACHE_MAGIC)
                out.writeInt(FAST_CACHE_VERSION)
                out.writeInt(tracks.size)
                for (t in tracks) {
                    out.writeLong(t.id)
                    out.writeUTF(t.contentUri.toString().take(500))
                    out.writeUTF(t.originalTitle.take(400))
                    out.writeUTF(t.originalArtist.take(300))
                    out.writeUTF(t.originalAlbum.take(300))
                    out.writeUTF(t.title.take(400))
                    out.writeUTF(t.artist.take(300))
                    out.writeUTF(t.album.take(300))
                    out.writeLong(t.albumId)
                    out.writeUTF(t.artworkUri.toString().take(500))
                    out.writeUTF((t.customArtworkPath ?: "").take(500))
                    out.writeBoolean(t.hasCustomMetadata)
                    out.writeLong(t.durationMs)
                    out.writeLong(t.dateAddedSec)
                    out.writeUTF(t.bucketId.take(200))
                    out.writeUTF(t.relativePath.take(400))
                    out.writeUTF(t.folderName.take(200))
                    out.writeLong(t.sizeBytes)
                    out.writeUTF(t.mimeType.take(100))
                    out.writeBoolean(t.isFavorite)
                    out.writeInt(t.playCount)
                    out.writeLong(t.lastPlayedAt)
                }
                out.flush()
            }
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

    // ==================== Hidden Tracks ====================

    suspend fun hideTrack(trackId: Long) = withContext(Dispatchers.IO) {
        musicDao.hideTrack(HiddenTrackEntity(trackId = trackId, hiddenAt = System.currentTimeMillis()))
    }

    suspend fun hideTracks(trackIds: List<Long>) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entities = trackIds.distinct().mapIndexed { idx, id ->
            HiddenTrackEntity(trackId = id, hiddenAt = now - idx)
        }
        if (entities.isNotEmpty()) {
            musicDao.insertHiddenTracks(entities)
        }
    }

    suspend fun unhideTrack(trackId: Long) = withContext(Dispatchers.IO) {
        musicDao.unhideTrack(trackId)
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

    // ==================== Device File Deletion ====================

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
