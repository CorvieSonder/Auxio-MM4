/*
 * Copyright (c) 2026 Auxio Project
 * QueueAlignment.kt is part of Auxio.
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
 
package org.oxycblt.auxio.playback.service

/**
 * Find out which items of an old queue are still in a new one that was made by leaving items out.
 *
 * @param old The items of the old queue.
 * @param new The items of the new queue.
 * @return For each item of [new], its index in [old]. Null if [new] is empty or is not [old] with
 *   some items left out.
 */
internal fun <T> alignQueue(old: List<T>, new: List<T>): IntArray? {
    if (new.isEmpty() || new.size > old.size) {
        return null
    }
    val kept = IntArray(new.size)
    var found = 0
    for ((index, item) in old.withIndex()) {
        if (found < new.size && item == new[found]) {
            kept[found++] = index
        }
    }
    return kept.takeIf { found == new.size }
}

/**
 * Get the ranges of a queue that are left out in an alignment from [alignQueue].
 *
 * @param kept The indices that are kept, in ascending order.
 * @param size The size of the queue.
 * @return The ranges between the kept indices, in ascending order.
 */
internal fun removedRanges(kept: IntArray, size: Int): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var next = 0
    for (index in kept) {
        if (index > next) {
            ranges.add(next until index)
        }
        next = index + 1
    }
    if (next < size) {
        ranges.add(next until size)
    }
    return ranges
}
