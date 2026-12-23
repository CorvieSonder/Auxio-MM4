/*
 * Copyright (c) 2026 Auxio Project
 * ReplacedQueueStore.kt is part of Auxio.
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

import javax.inject.Inject
import org.oxycblt.auxio.playback.state.RawQueue
import org.oxycblt.musikr.Music
import timber.log.Timber as L

/**
 * The queue from before a [QueueMode] replaced its songs. Holds no songs, as the library may be
 * reloaded before they are brought back.
 *
 * @param order The songs of the whole queue, in the order that they have without shuffle.
 * @param upcoming The positions in [order] of the songs to bring back, in the order that they would
 *   have played in.
 * @param mixed The songs that were added by a genre mix.
 */
data class ReplacedQueue(
    val order: List<Music.UID>,
    val upcoming: List<Int>,
    val mixed: Set<Music.UID>,
) {
    companion object {
        /**
         * Remember a queue that is about to be replaced.
         *
         * @param rawQueue The queue.
         * @param added The songs that were added to it. The ones added by a mode do not come back.
         */
        fun from(rawQueue: RawQueue, added: AddedSongs): ReplacedQueue {
            val positions =
                if (rawQueue.isShuffled) rawQueue.shuffledMapping else rawQueue.heap.indices
            return ReplacedQueue(
                rawQueue.heap.map { it.uid },
                positions.drop(rawQueue.resolveIndex() + 1).filter {
                    !added.isAutomatic(rawQueue.heap[it].uid)
                },
                added.mixed,
            )
        }
    }
}

/** Keeps a [ReplacedQueue] between app restarts. */
class ReplacedQueueStore @Inject constructor(private val dao: ReplacedQueueDao) {
    /** Read the stored queue, or null if there is none. */
    suspend fun read(): ReplacedQueue? =
        try {
            dao.getAll()
                .takeIf { it.isNotEmpty() }
                ?.let { items ->
                    ReplacedQueue(
                        items.map { it.songUid },
                        items.indices
                            .filter { items[it].upcomingAt != null }
                            .sortedBy { items[it].upcomingAt },
                        items.filter { it.isMixed }.mapTo(mutableSetOf()) { it.songUid },
                    )
                }
        } catch (e: Exception) {
            L.e("Unable to read the replaced queue")
            L.e(e.stackTraceToString())
            null
        }

    /** Store another queue, or none if null. */
    suspend fun write(queue: ReplacedQueue?) {
        val upcomingAt = queue?.upcoming.orEmpty().withIndex().associate { (at, id) -> id to at }
        val items =
            queue?.order.orEmpty().mapIndexed { id, uid ->
                ReplacedQueueItem(id, uid, upcomingAt[id], uid in queue?.mixed.orEmpty())
            }
        try {
            dao.replaceAll(items)
        } catch (e: Exception) {
            L.e("Unable to store the replaced queue")
            L.e(e.stackTraceToString())
        }
    }
}
