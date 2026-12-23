/*
 * Copyright (c) 2026 Auxio Project
 * QueuePlan.kt is part of Auxio.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
 
package org.oxycblt.auxio.playback.mode

import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song

/**
 * A change to the songs after the current one.
 *
 * @param remove The positions of the songs to remove.
 * @param insert The songs to insert, by the position that they go before. Positions are those after
 *   [remove] was applied, and the size of the queue adds to the end.
 * @param added The songs that are marked as added once the change is made.
 * @param extendMessage What went wrong when extending the queue, if anything.
 * @param betweenMessage What went wrong when adding random songs in between, if anything.
 */
data class QueuePlan(
    val remove: Set<Int>,
    val insert: Map<Int, List<Song>>,
    val added: AddedSongs,
    val extendMessage: QueueModeMessage?,
    val betweenMessage: QueueModeMessage?,
) {
    /** Whether there is nothing to change. */
    fun isEmpty() = remove.isEmpty() && insert.isEmpty()
}

/**
 * Plans how the songs after the current one have to change.
 *
 * @param library Every song that can be added.
 * @param queue The current queue.
 * @param index The position of the current song.
 * @param added The songs that were added before.
 */
class QueuePlanner(
    private val library: Collection<Song>,
    private val queue: List<Song>,
    private val index: Int,
    private val added: AddedSongs,
    private val seed: Song?,
    private val decadeExcluded: Set<Music.UID>,
) {
    /**
     * Plan a change.
     *
     * @param mode The [QueueMode] to extend the queue for, if any.
     * @param interleave Whether to add random songs between the next songs.
     * @param restart Whether [mode] was just picked. Removes the songs that the last one added and
     *   extends the queue right away, no matter how many songs are left.
     */
    fun plan(
        mode: QueueMode?,
        interleave: Boolean,
        restart: Boolean,
    ): QueuePlan {
        val queued = queue.mapTo(mutableSetOf()) { it.uid }
        val isFull = library.all { it.uid in queued }
        val remove = mutableSetOf<Int>()
        if (restart) {
            (index + 1..queue.lastIndex).filterTo(remove) { queue[it].uid in added.extended }
        }
        val kept = queue.indices.filter { it !in remove }
        val keptSongs = kept.map { queue[it] }
        val picked = extend(keptSongs, mode, restart)
        val extension = picked.orEmpty()
        val songs = keptSongs + extension
        val gaps = if (interleave) findGaps(songs, added.interleaved) else emptyList()

        val bringForward = isFull && gaps.isNotEmpty()
        val between =
            if (bringForward) {
                val moved =
                    (gaps.last() + 1..kept.lastIndex)
                        .map { kept[it] }
                        .filter {
                            queue[it].uid !in added.interleaved && queue[it].uid !in added.queued
                        }
                        .shuffled()
                        .take(gaps.size)
                remove += moved
                moved.map { queue[it] }
            } else {
                library.pickRandom(queued + extension.map { it.uid }, gaps.size)
            }

        val end = queue.size - remove.size
        val insert = mutableMapOf<Int, MutableList<Song>>()
        fun insertAt(position: Int, song: Song) {
            insert.getOrPut(position.coerceAtMost(end)) { mutableListOf() } += song
        }
        val betweenAfter = gaps.zip(between).toMap()
        for (i in index..songs.lastIndex) {
            if (i >= kept.size) insertAt(i, songs[i])
            betweenAfter[i]?.let { insertAt(i + 1, it) }
        }

        val present = songs.mapTo(mutableSetOf()) { it.uid }
        return QueuePlan(
            remove,
            insert,
            added.copy(
                extended = added.extended.intersect(present) + extension.map { it.uid },
                interleaved = added.interleaved.intersect(present) + between.map { it.uid },
            ),
            extendMessage =
                when {
                    picked == null || picked.isNotEmpty() -> null
                    mode == QueueMode.DECADE_SHUFFLE -> QueueModeMessage.NO_SAME_DECADE
                    mode == QueueMode.MOOD_SHUFFLE -> QueueModeMessage.NO_SAME_MOOD
                    isFull -> QueueModeMessage.LIBRARY_QUEUED
                    mode == QueueMode.EXTEND_BY_GENRE -> QueueModeMessage.NO_SAME_GENRE
                    mode == QueueMode.EXTEND_BY_ARTIST -> QueueModeMessage.NO_SAME_ARTIST
                    else -> QueueModeMessage.LIBRARY_QUEUED
                },
            betweenMessage =
                QueueModeMessage.NOTHING_BETWEEN.takeIf {
                    gaps.isNotEmpty() && between.isEmpty()
                },
        )
    }

    /** Pick songs to extend the queue with. Returns null if it does not have to be extended yet. */
    private fun extend(songs: List<Song>, mode: QueueMode?, now: Boolean): List<Song>? {
        if (mode == null) return null
        if (!now && songs.lastIndex - index > MIN_LEFT) return null
        val exclude = songs.mapTo(mutableSetOf()) { it.uid }
        if (mode.replaces) {
            return seed
                ?.let { library.pickSimilar(mode, it, exclude, BATCH, decadeExcluded) }
                .orEmpty()
        }
        // Go by the last song that no mode added, so that the added songs do not drift away from
        // what the user picked.
        val last =
            queue.subList(0, index + 1).lastOrNull { !added.isAutomatic(it.uid) } ?: queue[index]
        return library.pickSimilar(mode, last, exclude, BATCH)
    }

    /** Find the positions that a random song is missing after, up to [AHEAD] songs ahead. */
    private fun findGaps(songs: List<Song>, interleaved: Set<Music.UID>): List<Int> {
        val upcoming = index + 1..songs.lastIndex
        val present = upcoming.filter { songs[it].uid in interleaved }
        // Do not fill gaps before the last random song. Those are from edits by the user.
        val start = present.lastOrNull() ?: index
        return (start..songs.lastIndex)
            .filter { songs[it].uid !in interleaved }
            .take((AHEAD - present.size).coerceAtLeast(0))
    }

    companion object {
        /** Extend the queue once there are this many songs or fewer after the current one. */
        private const val MIN_LEFT = 5
        /** How many songs to extend the queue with at once. */
        const val BATCH = 10
        /** How many random songs to keep ready between the next songs. */
        private const val AHEAD = 10
    }
}
