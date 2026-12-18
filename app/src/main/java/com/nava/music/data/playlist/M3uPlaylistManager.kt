package com.nava.music.data.playlist

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.nava.music.data.local.db.MusicDao
import com.nava.music.data.local.db.PlaylistEntity
import com.nava.music.data.local.db.PlaylistTrackCrossRef
import com.nava.music.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.util.Locale

sealed interface M3uImportResult {
    data class Success(
        val playlistName: String,
        val matchedCount: Int,
        val totalEntries: Int
    ) : M3uImportResult

    data class NoMatches(val totalEntries: Int) : M3uImportResult
    data object EmptyFile : M3uImportResult
    data object Error : M3uImportResult
}

sealed interface M3uExportResult {
    data class Success(val playlistName: String, val exportedCount: Int) : M3uExportResult
    data object EmptyPlaylist : M3uExportResult
    data object Error : M3uExportResult
}

private data class M3uEntry(
    val rawPath: String,
    val extInfTitle: String?
)

class M3uPlaylistManager(
    private val context: Context,
    private val musicDao: MusicDao
) {

    suspend fun exportPlaylistToUri(
        destinationUri: Uri,
        playlistName: String,
        tracks: List<Track>
    ): M3uExportResult = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext M3uExportResult.EmptyPlaylist

        try {
            val fileNamesById = queryDisplayNamesById()
            val content = buildString {
                append("#EXTM3U\n")
                val safePlaylistTitle = playlistName.replace('\n', ' ').replace('\r', ' ').trim()
                if (safePlaylistTitle.isNotEmpty()) {
                    append("#PLAYLIST:").append(safePlaylistTitle).append('\n')
                }
                for (track in tracks) {
                    val durationSec = (track.durationMs / 1000L).coerceAtLeast(0L)
                    val artist = track.artist.replace('\n', ' ').replace('\r', ' ').trim()
                    val title = track.title.replace('\n', ' ').replace('\r', ' ').trim()
                    val displayMeta = if (artist.isNotBlank() && !artist.equals("Unknown Artist", ignoreCase = true)) {
                        "$artist - $title"
                    } else {
                        title
                    }
                    append("#EXTINF:").append(durationSec).append(',').append(displayMeta).append('\n')

                    val fileName = fileNamesById[track.id]?.takeIf { it.isNotBlank() }
                        ?: "${sanitizeFilePart(track.title)}${extensionFromMime(track.mimeType)}"
                    val folderPrefix = track.relativePath
                        .replace('\\', '/')
                        .trim()
                        .trimStart('/')
                        .let { if (it.isNotEmpty() && !it.endsWith('/')) "$it/" else it }
                    append(folderPrefix).append(fileName).append('\n')
                }
            }

            val stream = context.contentResolver.openOutputStream(destinationUri, "wt")
                ?: return@withContext M3uExportResult.Error
            stream.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            M3uExportResult.Success(playlistName = playlistName, exportedCount = tracks.size)
        } catch (_: Throwable) {
            M3uExportResult.Error
        }
    }

    suspend fun importPlaylistFromUri(
        sourceUri: Uri,
        availableTracks: List<Track>,
        fallbackName: String
    ): M3uImportResult = withContext(Dispatchers.IO) {
        try {
            val rawText = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: return@withContext M3uImportResult.Error

            val cleanedText = rawText.removePrefix("\uFEFF")
            val lines = cleanedText.lineSequence().map { it.trim() }.toList()

            var playlistDirectiveName: String? = null
            var pendingExtInf: String? = null
            val entries = mutableListOf<M3uEntry>()

            for (line in lines) {
                if (line.isEmpty()) continue
                when {
                    line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                        val candidate = line.substringAfter(':').trim()
                        if (candidate.isNotEmpty()) playlistDirectiveName = candidate
                    }
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val afterComma = line.substringAfter(',', missingDelimiterValue = "").trim()
                        pendingExtInf = afterComma.ifEmpty { null }
                    }
                    line.startsWith("#") -> {
                        // Ignore other M3U comment/metadata directives
                    }
                    else -> {
                        entries.add(M3uEntry(rawPath = line, extInfTitle = pendingExtInf))
                        pendingExtInf = null
                    }
                }
            }

            if (entries.isEmpty()) return@withContext M3uImportResult.EmptyFile

            // Build fast lookup indexes over the user's current library
            val displayNamesById = queryDisplayNamesById()
            val byRelativePath = HashMap<String, Track>(availableTracks.size)
            val byFileName = HashMap<String, MutableList<Track>>(availableTracks.size)
            val byFileStem = HashMap<String, MutableList<Track>>(availableTracks.size)
            val byArtistTitle = HashMap<String, Track>(availableTracks.size)
            val byTitleOnly = HashMap<String, MutableList<Track>>(availableTracks.size)

            for (track in availableTracks) {
                val fileName = displayNamesById[track.id]?.trim().orEmpty()
                if (fileName.isNotEmpty()) {
                    val normFileName = normalizeToken(fileName)
                    val folder = normalizePathForMatch(track.relativePath).trimEnd('/')
                    val fullRel = if (folder.isNotEmpty()) "$folder/$normFileName" else normFileName
                    byRelativePath.putIfAbsent(fullRel, track)
                    byFileName.getOrPut(normFileName) { mutableListOf() }.add(track)

                    val stem = normalizeMatchText(fileName.substringBeforeLast('.'))
                    if (stem.isNotEmpty()) {
                        byFileStem.getOrPut(stem) { mutableListOf() }.add(track)
                    }
                }

                val normTitle = normalizeMatchText(track.title)
                val normArtist = normalizeMatchText(track.artist)
                if (normTitle.isNotEmpty()) {
                    byTitleOnly.getOrPut(normTitle) { mutableListOf() }.add(track)
                    if (normArtist.isNotEmpty()) {
                        byArtistTitle.putIfAbsent("$normArtist|$normTitle", track)
                    }
                }
            }

            val matchedIds = LinkedHashSet<Long>()
            for (entry in entries) {
                val matched = matchEntry(
                    entry = entry,
                    byRelativePath = byRelativePath,
                    byFileName = byFileName,
                    byFileStem = byFileStem,
                    byArtistTitle = byArtistTitle,
                    byTitleOnly = byTitleOnly
                )
                if (matched != null) {
                    matchedIds.add(matched.id)
                }
            }

            if (matchedIds.isEmpty()) {
                return@withContext M3uImportResult.NoMatches(totalEntries = entries.size)
            }

            val resolvedName = playlistDirectiveName?.takeIf { it.isNotBlank() }
                ?: queryDocumentDisplayName(sourceUri)
                    ?.replace(Regex("\\.(m3u8|m3u)$", RegexOption.IGNORE_CASE), "")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                ?: fallbackName

            val now = System.currentTimeMillis()
            val playlistId = musicDao.insertPlaylist(
                PlaylistEntity(name = resolvedName, createdAt = now)
            )
            val crossRefs = matchedIds.mapIndexed { index, trackId ->
                PlaylistTrackCrossRef(
                    playlistId = playlistId,
                    trackId = trackId,
                    addedAt = now + index,
                    position = index
                )
            }
            musicDao.insertPlaylistTracks(crossRefs)

            M3uImportResult.Success(
                playlistName = resolvedName,
                matchedCount = matchedIds.size,
                totalEntries = entries.size
            )
        } catch (_: Throwable) {
            M3uImportResult.Error
        }
    }

    private fun matchEntry(
        entry: M3uEntry,
        byRelativePath: Map<String, Track>,
        byFileName: Map<String, List<Track>>,
        byFileStem: Map<String, List<Track>>,
        byArtistTitle: Map<String, Track>,
        byTitleOnly: Map<String, List<Track>>
    ): Track? {
        val normalizedPath = normalizePathForMatch(entry.rawPath)
        if (normalizedPath.isNotEmpty()) {
            // 1. Exact relative path match
            byRelativePath[normalizedPath]?.let { return it }

            // 1b. Suffix match (handles extra parent folder prefixes from other apps / SD cards)
            val segments = normalizedPath.split('/').filter { it.isNotEmpty() }
            if (segments.size >= 2) {
                for (tailLen in minOf(segments.size, 4) downTo 2) {
                    val suffix = segments.takeLast(tailLen).joinToString("/")
                    byRelativePath[suffix]?.let { return it }
                    val suffixMatch = byRelativePath.entries.firstOrNull { (key, _) ->
                        key.endsWith("/$suffix")
                    }?.value
                    if (suffixMatch != null) return suffixMatch
                }
            }

            // 2. Exact filename match
            val fileName = segments.lastOrNull().orEmpty()
            if (fileName.isNotEmpty()) {
                val fileCandidates = byFileName[fileName]
                if (!fileCandidates.isNullOrEmpty()) {
                    return pickBestCandidate(fileCandidates, normalizedPath)
                }

                // 3. Filename stem match (ignores extension differences)
                val stem = normalizeMatchText(fileName.substringBeforeLast('.'))
                if (stem.isNotEmpty()) {
                    val stemCandidates = byFileStem[stem]
                    if (!stemCandidates.isNullOrEmpty()) {
                        return pickBestCandidate(stemCandidates, normalizedPath)
                    }
                }
            }
        }

        // 4. Normalized #EXTINF metadata match ("Artist - Title" or "Title")
        val extInf = entry.extInfTitle?.trim().orEmpty()
        if (extInf.isNotEmpty()) {
            val dashParts = extInf.split(Regex("\\s[-–—]\\s"), limit = 2)
            if (dashParts.size == 2) {
                val a = normalizeMatchText(dashParts[0])
                val t = normalizeMatchText(dashParts[1])
                if (a.isNotEmpty() && t.isNotEmpty()) {
                    byArtistTitle["$a|$t"]?.let { return it }
                    byArtistTitle["$t|$a"]?.let { return it }
                }
                if (t.isNotEmpty()) {
                    val titleMatches = byTitleOnly[t]
                    if (titleMatches?.size == 1) return titleMatches.first()
                }
            } else {
                val full = normalizeMatchText(extInf)
                if (full.isNotEmpty()) {
                    val titleMatches = byTitleOnly[full]
                    if (!titleMatches.isNullOrEmpty()) return titleMatches.first()
                }
            }
        }

        return null
    }

    private fun pickBestCandidate(candidates: List<Track>, normalizedEntryPath: String): Track {
        if (candidates.size == 1) return candidates.first()
        val entryFolder = normalizedEntryPath.substringBeforeLast('/', missingDelimiterValue = "")
        val entryFolderName = entryFolder.substringAfterLast('/', missingDelimiterValue = "")
        if (entryFolderName.isNotEmpty()) {
            candidates.firstOrNull { track ->
                normalizeToken(track.folderName) == entryFolderName
            }?.let { return it }
        }
        return candidates.first()
    }

    private fun queryDisplayNamesById(): Map<Long, String> {
        val result = HashMap<Long, String>()
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        runCatching {
            context.contentResolver.query(collectionUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                if (nameCol >= 0) {
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol)
                        if (!name.isNullOrBlank()) {
                            result[id] = name
                        }
                    }
                }
            }
        }
        return result
    }

    private fun queryDocumentDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) cursor.getString(col) else null
                } else null
            }
        }.getOrNull()
    }

    private fun normalizePathForMatch(raw: String): String {
        var value = raw.trim().removePrefix("file://")
        if (value.contains('%')) {
            value = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        }
        value = value.replace('\\', '/')
            .replace(Regex("/+"), "/")
            .trim()
            .removePrefix("./")

        val prefixes = listOf(
            "/storage/emulated/0/",
            "/storage/emulated/0",
            "/sdcard/",
            "/sdcard",
            "primary:"
        )
        for (prefix in prefixes) {
            if (value.startsWith(prefix, ignoreCase = true)) {
                value = value.substring(prefix.length)
                break
            }
        }
        // Strip removable SD card mount roots like /storage/ABCD-1234/
        value = value.replaceFirst(Regex("^/storage/[^/]+/?", RegexOption.IGNORE_CASE), "")

        // Collapse ../ or ./ segments cleanly
        val resolved = ArrayDeque<String>()
        for (part in value.split('/')) {
            when {
                part.isEmpty() || part == "." -> continue
                part == ".." -> if (resolved.isNotEmpty()) resolved.removeLast()
                else -> resolved.addLast(part)
            }
        }
        return resolved.joinToString("/").lowercase(Locale.ROOT)
    }

    private fun normalizeToken(raw: String): String =
        raw.trim().lowercase(Locale.ROOT)

    private fun normalizeMatchText(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .replace(Regex("[_\\-.]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun sanitizeFilePart(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "track" }

    private fun extensionFromMime(mimeType: String): String = when (mimeType.lowercase(Locale.US)) {
        "audio/mpeg", "audio/mp3" -> ".mp3"
        "audio/mp4", "audio/m4a", "audio/x-m4a" -> ".m4a"
        "audio/flac", "audio/x-flac" -> ".flac"
        "audio/ogg", "application/ogg" -> ".ogg"
        "audio/opus" -> ".opus"
        "audio/wav", "audio/x-wav", "audio/wave" -> ".wav"
        "audio/aac" -> ".aac"
        else -> ".mp3"
    }
}
