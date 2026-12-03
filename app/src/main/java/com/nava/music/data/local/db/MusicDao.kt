package com.nava.music.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {

    // ==================== Playlists ====================

    @Query(
        """
        SELECT p.id, p.name, p.created_at, COUNT(pt.track_id) AS track_count
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON p.id = pt.playlist_id
        GROUP BY p.id
        ORDER BY p.created_at DESC
        """
    )
    fun observePlaylistsWithCounts(): Flow<List<PlaylistWithCountRow>>

    @Query("SELECT * FROM playlists ORDER BY created_at DESC")
    suspend fun getAllPlaylistsSnapshot(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlist_id, position ASC, added_at ASC")
    suspend fun getAllPlaylistCrossRefsSnapshot(): List<PlaylistTrackCrossRef>

    @Query(
        """
        SELECT track_id FROM playlist_tracks
        WHERE playlist_id = :playlistId
        ORDER BY position ASC, added_at ASC
        """
    )
    fun observeTrackIdsForPlaylist(playlistId: Long): Flow<List<Long>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlist_id = :playlistId")
    suspend fun getMaxPlaylistPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylists(playlists: List<PlaylistEntity>)

    @Query("UPDATE playlists SET name = :newName WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, newName: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistTrack(crossRef: PlaylistTrackCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTracks(crossRefs: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId AND track_id = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearAllPlaylistTracks()

    @Query("DELETE FROM playlists")
    suspend fun clearAllPlaylists()

    @Transaction
    suspend fun addTrackToPlaylistEnd(playlistId: Long, trackId: Long) {
        val nextPos = getMaxPlaylistPosition(playlistId) + 1
        insertPlaylistTrack(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackId,
                addedAt = System.currentTimeMillis(),
                position = nextPos
            )
        )
    }

    @Transaction
    suspend fun replaceAllPlaylists(
        playlists: List<PlaylistEntity>,
        crossRefs: List<PlaylistTrackCrossRef>
    ) {
        clearAllPlaylistTracks()
        clearAllPlaylists()
        insertPlaylists(playlists)
        insertPlaylistTracks(crossRefs)
    }

    // ==================== Favorites ====================

    @Query("SELECT track_id FROM favorites ORDER BY added_at DESC")
    fun observeFavoriteTrackIds(): Flow<List<Long>>

    @Query("SELECT * FROM favorites ORDER BY added_at DESC")
    suspend fun getAllFavoritesSnapshot(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE track_id = :trackId)")
    suspend fun isFavorite(trackId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(favorites: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE track_id = :trackId")
    suspend fun removeFavorite(trackId: Long)

    @Query("DELETE FROM favorites")
    suspend fun clearAllFavorites()

    @Transaction
    suspend fun toggleFavorite(trackId: Long): Boolean {
        return if (isFavorite(trackId)) {
            removeFavorite(trackId)
            false
        } else {
            addFavorite(FavoriteEntity(trackId = trackId, addedAt = System.currentTimeMillis()))
            true
        }
    }

    @Transaction
    suspend fun replaceAllFavorites(favorites: List<FavoriteEntity>) {
        clearAllFavorites()
        insertFavorites(favorites)
    }

    // ==================== Track Stats ====================

    @Query("SELECT * FROM track_stats")
    fun observeAllTrackStats(): Flow<List<TrackStatsEntity>>

    @Query("SELECT * FROM track_stats")
    suspend fun getAllTrackStatsSnapshot(): List<TrackStatsEntity>

    @Query("SELECT * FROM track_stats WHERE track_id = :trackId LIMIT 1")
    suspend fun getTrackStats(trackId: Long): TrackStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrackStats(stats: TrackStatsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTrackStats(stats: List<TrackStatsEntity>)

    @Query("DELETE FROM track_stats")
    suspend fun clearAllTrackStats()

    @Transaction
    suspend fun recordQualifiedPlay(trackId: Long, playedAtMs: Long = System.currentTimeMillis()) {
        val current = getTrackStats(trackId)
        val updated = TrackStatsEntity(
            trackId = trackId,
            playCount = (current?.playCount ?: 0) + 1,
            lastPlayedAt = playedAtMs
        )
        upsertTrackStats(updated)
    }

    @Transaction
    suspend fun replaceAllTrackStats(stats: List<TrackStatsEntity>) {
        clearAllTrackStats()
        insertAllTrackStats(stats)
    }

    // ==================== Metadata Overrides ====================

    @Query("SELECT * FROM metadata_overrides")
    fun observeAllMetadataOverrides(): Flow<List<MetadataOverrideEntity>>

    @Query("SELECT * FROM metadata_overrides")
    suspend fun getAllMetadataOverridesSnapshot(): List<MetadataOverrideEntity>

    @Query("SELECT * FROM metadata_overrides WHERE track_id = :trackId LIMIT 1")
    suspend fun getMetadataOverride(trackId: Long): MetadataOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadataOverride(override: MetadataOverrideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllMetadataOverrides(overrides: List<MetadataOverrideEntity>)

    @Query("DELETE FROM metadata_overrides WHERE track_id = :trackId")
    suspend fun deleteMetadataOverride(trackId: Long)

    @Query("DELETE FROM metadata_overrides")
    suspend fun clearAllMetadataOverrides()

    @Transaction
    suspend fun replaceAllMetadataOverrides(overrides: List<MetadataOverrideEntity>) {
        clearAllMetadataOverrides()
        insertAllMetadataOverrides(overrides)
    }

    // ==================== Hidden Tracks ====================

    @Query("SELECT track_id FROM hidden_tracks ORDER BY hidden_at DESC")
    fun observeHiddenTrackIds(): Flow<List<Long>>

    @Query("SELECT * FROM hidden_tracks ORDER BY hidden_at DESC")
    suspend fun getAllHiddenTracksSnapshot(): List<HiddenTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun hideTrack(entity: HiddenTrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHiddenTracks(entities: List<HiddenTrackEntity>)

    @Query("DELETE FROM hidden_tracks WHERE track_id = :trackId")
    suspend fun unhideTrack(trackId: Long)

    @Query("DELETE FROM hidden_tracks")
    suspend fun clearAllHiddenTracks()

    @Transaction
    suspend fun replaceAllHiddenTracks(entities: List<HiddenTrackEntity>) {
        clearAllHiddenTracks()
        insertHiddenTracks(entities)
    }

    // ==================== Cleanup on Device Deletion ====================

    @Query("DELETE FROM playlist_tracks WHERE track_id = :trackId")
    suspend fun removeTrackFromAllPlaylists(trackId: Long)

    @Query("DELETE FROM track_stats WHERE track_id = :trackId")
    suspend fun deleteTrackStats(trackId: Long)

    @Transaction
    suspend fun purgeTrackData(trackId: Long) {
        removeTrackFromAllPlaylists(trackId)
        removeFavorite(trackId)
        deleteTrackStats(trackId)
        deleteMetadataOverride(trackId)
        unhideTrack(trackId)
    }
}
