package com.nava.music.playback

import com.nava.music.domain.model.Track
import kotlin.random.Random

/**
 * Manages canonical vs. truly shuffled playback order without consecutive repeats.
 * Guarantees every track in the list is played once before a new randomized cycle begins,
 * while supporting deterministic Play Next insertion at (currentIndex + 1) in both modes.
 */
class ShuffleEngine(
    private val random: Random = Random.Default
) {
    private var originalOrder: List<Track> = emptyList()
    private var activeQueue: MutableList<Track> = mutableListOf()
    private var shuffleEnabled: Boolean = false

    fun getQueue(): List<Track> = activeQueue.toList()

    fun isShuffleEnabled(): Boolean = shuffleEnabled

    /**
     * Initializes a new queue from a source list.
     * Returns Pair(newActiveQueue, startIndexInActiveQueue).
     */
    fun buildQueue(
        sourceTracks: List<Track>,
        startIndex: Int,
        enableShuffle: Boolean
    ): Pair<List<Track>, Int> {
        if (sourceTracks.isEmpty()) {
            originalOrder = emptyList()
            activeQueue = mutableListOf()
            shuffleEnabled = enableShuffle
            return emptyList<Track>() to -1
        }

        val safeStartIndex = startIndex.coerceIn(0, sourceTracks.lastIndex)
        originalOrder = sourceTracks.toList()
        shuffleEnabled = enableShuffle

        if (!enableShuffle) {
            activeQueue = sourceTracks.toMutableList()
            return activeQueue.toList() to safeStartIndex
        }

        val anchorTrack = sourceTracks[safeStartIndex]
        val remaining = sourceTracks.filterIndexed { index, _ -> index != safeStartIndex }.toMutableList()
        fisherYatesShuffle(remaining)

        activeQueue = mutableListOf<Track>().apply {
            add(anchorTrack)
            addAll(remaining)
        }
        return activeQueue.toList() to 0
    }

    /**
     * Toggles shuffle while keeping [currentTrack] active without interruption.
     * Returns Pair(newActiveQueue, newIndexOfCurrentTrack).
     */
    fun setShuffleEnabled(enabled: Boolean, currentIndex: Int): Pair<List<Track>, Int> {
        if (activeQueue.isEmpty()) {
            shuffleEnabled = enabled
            return emptyList<Track>() to -1
        }
        val safeCurIdx = currentIndex.coerceIn(0, activeQueue.lastIndex)
        val currentTrack = activeQueue[safeCurIdx]
        shuffleEnabled = enabled

        if (enabled) {
            // Keep already-played history before currentTrack (optional) or put currentTrack at index 0
            // and shuffle all remaining unplayed tracks cleanly with zero duplicates.
            val others = originalOrder.filter { it.id != currentTrack.id }.toMutableList()
            // Preserve any extra Play Next tracks that weren't in originalOrder
            val originalIds = originalOrder.mapTo(HashSet()) { it.id }
            activeQueue.forEach { queued ->
                if (queued.id != currentTrack.id && !originalIds.contains(queued.id)) {
                    others.add(queued)
                }
            }
            fisherYatesShuffle(others)

            activeQueue = mutableListOf<Track>().apply {
                add(currentTrack)
                addAll(others)
            }
            return activeQueue.toList() to 0
        } else {
            // Restore canonical original order and find currentTrack's canonical index
            val restored = originalOrder.toMutableList()
            var targetIndex = restored.indexOfFirst { it.id == currentTrack.id }
            if (targetIndex == -1) {
                restored.add(0, currentTrack)
                targetIndex = 0
            }
            activeQueue = restored
            return activeQueue.toList() to targetIndex
        }
    }

    /**
     * Generates a fresh no-repeat cycle when RepeatMode.ALL wraps around in Shuffle mode.
     * Guarantees the first track of the new cycle is never equal to [lastPlayedTrackId] when size > 1.
     */
    fun reshuffleForNewCycle(lastPlayedTrackId: Long): List<Track> {
        if (originalOrder.size <= 1) {
            activeQueue = originalOrder.toMutableList()
            return activeQueue.toList()
        }
        val nextCycle = originalOrder.toMutableList()
        fisherYatesShuffle(nextCycle)
        if (nextCycle.first().id == lastPlayedTrackId) {
            val swapIdx = random.nextInt(1, nextCycle.size)
            val tmp = nextCycle[0]
            nextCycle[0] = nextCycle[swapIdx]
            nextCycle[swapIdx] = tmp
        }
        activeQueue = nextCycle
        return activeQueue.toList()
    }

    /**
     * Inserts [track] immediately at (currentIndex + 1).
     * If the same track already sits later in the queue, it is moved forward to (currentIndex + 1)
     * rather than creating an unwanted duplicate, without scrambling the rest of the queue.
     * Returns PlayNextMutation describing the exact ExoPlayer operation to apply smoothly.
     */
    fun insertPlayNext(track: Track, currentIndex: Int): PlayNextMutation {
        if (activeQueue.isEmpty()) {
            originalOrder = listOf(track)
            activeQueue = mutableListOf(track)
            return PlayNextMutation(
                updatedQueue = activeQueue.toList(),
                insertedAtIndex = 0,
                movedFromIndex = null,
                wasEmptyQueue = true
            )
        }

        val safeCurIdx = currentIndex.coerceIn(0, activeQueue.lastIndex)
        val targetInsertIdx = (safeCurIdx + 1).coerceAtMost(activeQueue.size)

        // Check if track already exists strictly after currentIndex
        val existingLaterIdx = (safeCurIdx + 1 until activeQueue.size)
            .firstOrNull { activeQueue[it].id == track.id }

        return if (existingLaterIdx != null) {
            if (existingLaterIdx == targetInsertIdx) {
                // Already next in line
                PlayNextMutation(
                    updatedQueue = activeQueue.toList(),
                    insertedAtIndex = targetInsertIdx,
                    movedFromIndex = existingLaterIdx,
                    wasEmptyQueue = false
                )
            } else {
                val removed = activeQueue.removeAt(existingLaterIdx)
                activeQueue.add(targetInsertIdx, removed)
                PlayNextMutation(
                    updatedQueue = activeQueue.toList(),
                    insertedAtIndex = targetInsertIdx,
                    movedFromIndex = existingLaterIdx,
                    wasEmptyQueue = false
                )
            }
        } else {
            activeQueue.add(targetInsertIdx, track)
            PlayNextMutation(
                updatedQueue = activeQueue.toList(),
                insertedAtIndex = targetInsertIdx,
                movedFromIndex = null,
                wasEmptyQueue = false
            )
        }
    }

    /**
     * Synchronizes updated Track metadata (title/artist/cover/favorite/stats) into both
     * canonical and active queues without changing order.
     */
    fun syncTrackMetadata(updatedTracksById: Map<Long, Track>): List<Track> {
        if (originalOrder.isNotEmpty()) {
            originalOrder = originalOrder.map { old -> updatedTracksById[old.id] ?: old }
        }
        if (activeQueue.isNotEmpty()) {
            for (i in activeQueue.indices) {
                val updated = updatedTracksById[activeQueue[i].id]
                if (updated != null) {
                    activeQueue[i] = updated
                }
            }
        }
        return activeQueue.toList()
    }

    private fun fisherYatesShuffle(list: MutableList<Track>) {
        for (i in list.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = list[i]
            list[i] = list[j]
            list[j] = tmp
        }
    }
}

data class PlayNextMutation(
    val updatedQueue: List<Track>,
    val insertedAtIndex: Int,
    val movedFromIndex: Int?,
    val wasEmptyQueue: Boolean
)
