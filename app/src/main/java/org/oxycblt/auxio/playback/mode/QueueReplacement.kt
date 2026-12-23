/*
 * Copyright (c) 2026 Auxio Project
 * QueueReplacement.kt is part of Auxio.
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

import androidx.annotation.StringRes
import org.oxycblt.auxio.R
import org.oxycblt.auxio.playback.state.RawQueue
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song

/**
 * A change to the whole queue that the user can take back.
 *
 * @param text The message to show along with the undo button.
 */
enum class QueueUndo(@StringRes val text: Int) {
    /** Every song but the current one was removed. */
    CLEARED(R.string.lng_queue_cleared),
    /** The songs still to come were replaced. */
    REPLACED(R.string.lng_queue_replaced),
}

/**
 * Replace the songs after the current one. The order of the others stays the same, also once
 * shuffle is turned off.
 *
 * @param songs The songs to add to the end of the queue.
 * @param keep Whether to keep a song that is after the current one.
 * @return The new queue.
 */
fun RawQueue.replaceUpcoming(songs: List<Song>, keep: (Song) -> Boolean): RawQueue {
    val index = resolveIndex()
    if (!isShuffled) {
        val kept = heap.filterIndexed { i, song -> i <= index || keep(song) }
        return RawQueue(kept + songs, emptyList(), heapIndex)
    }
    val mapping = shuffledMapping.filterIndexed { i, at -> i <= index || keep(heap[at]) }
    val kept = mapping.sorted()
    // Where each kept song goes, as the removed ones leave no gaps.
    val moved = kept.withIndex().associate { (new, old) -> old to new }
    return RawQueue(
        kept.map { heap[it] } + songs,
        mapping.map(moved::getValue) + (kept.size until kept.size + songs.size),
        moved.getValue(heapIndex),
    )
}

/**
 * Add songs to the end of the queue, and keep the order that songs had in another queue for when
 * shuffle is turned off.
 *
 * @param songs The songs to add.
 * @param original The unshuffled order of the other queue. Songs that it does not have go last.
 * @return The new queue.
 */
fun RawQueue.append(songs: List<Song>, original: List<Music.UID>): RawQueue {
    if (!isShuffled) {
        return RawQueue(heap + songs, emptyList(), heapIndex)
    }
    val positions = original.withIndex().associate { (at, uid) -> uid to at }
    val queue = resolveSongs() + songs
    val order = queue.indices.sortedBy { positions[queue[it].uid] ?: Int.MAX_VALUE }
    val mapping = IntArray(queue.size)
    order.forEachIndexed { at, i -> mapping[i] = at }
    return RawQueue(order.map { queue[it] }, mapping.toList(), mapping[resolveIndex()])
}
