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
) {
    /**
     * Plan a change.
     *
     * @param mode The [QueueMode] to extend the queue for, if any.
     * @param clean Whether to remove the random songs that are still to come.
     * @param drop Whether [clean] also removes songs that were only brought forward from further
     *   back, instead of putting them back at the end.
     * @param interleave Whether to add random songs between the next songs.
     * @param restart Whether [mode] was just picked. Removes the songs that the last one added and
     *   extends the queue right away, no matter how many songs are left.
     */
    fun plan(
        mode: QueueMode?,
        clean: Boolean,
        drop: Boolean,
        interleave: Boolean,
        restart: Boolean,
    ): QueuePlan {
        val queued = queue.mapTo(mutableSetOf()) { it.uid }
        val isFull = library.all { it.uid in queued }
        val remove = mutableSetOf<Int>()
        if (clean) {
            (index + 1..queue.lastIndex).filterTo(remove) { queue[it].uid in added.interleaved }
        }
        val removed = remove.map { queue[it] }
        if (restart) {
            (index + 1..queue.lastIndex).filterTo(remove) { queue[it].uid in added.extended }
        }
        val interleaved = added.interleaved - removed.mapTo(mutableSetOf()) { it.uid }
        val kept = queue.indices.filter { it !in remove }
        val keptSongs = kept.map { queue[it] }
        val picked = extend(keptSongs, mode, restart)
        val extension = picked.orEmpty()
        val putBack =
            if (drop) emptyList() else removed.filter { it.uid in added.moved && it !in extension }
        val songs = keptSongs + extension
        val gaps = if (interleave) findGaps(songs, interleaved) else emptyList()

        val bringForward = isFull && gaps.isNotEmpty()
        val between =
            if (bringForward) {
                val moved =
                    (gaps.last() + 1..kept.lastIndex)
                        .map { kept[it] }
                        .filter { queue[it].uid !in interleaved && queue[it].uid !in added.queued }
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
        putBack.forEach { insertAt(end, it) }

        val present = songs.mapTo(mutableSetOf()) { it.uid }
        val nowMoved = if (bringForward) between.map { it.uid } else emptyList()
        return QueuePlan(
            remove,
            insert,
            AddedSongs(
                extended = added.extended.intersect(present) + extension.map { it.uid },
                interleaved = interleaved.intersect(present) + between.map { it.uid },
                moved = added.moved.intersect(interleaved).intersect(present) + nowMoved,
                queued = added.queued,
            ),
            extendMessage =
                when {
                    picked == null || picked.isNotEmpty() -> null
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
        // Go by the last song that no mode added, so that the added songs do not drift away from
        // what the user picked.
        val seed =
            queue.subList(0, index + 1).lastOrNull { !added.isAutomatic(it.uid) } ?: queue[index]
        return library.pickSimilar(mode, seed, songs.mapTo(mutableSetOf()) { it.uid }, BATCH)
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

    private companion object {
        /** Extend the queue once there are this many songs or fewer after the current one. */
        const val MIN_LEFT = 5
        /** How many songs to extend the queue with at once. */
        const val BATCH = 10
        /** How many random songs to keep ready between the next songs. */
        const val AHEAD = 10
    }
}
