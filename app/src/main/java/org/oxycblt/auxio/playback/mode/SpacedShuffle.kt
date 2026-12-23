/*
 * Copyright (c) 2026 Auxio Project
 * SpacedShuffle.kt is part of Auxio.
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

import kotlin.math.roundToInt
import kotlin.random.Random
import org.oxycblt.musikr.Song

/**
 * Shuffle songs so that the ones by the same artist or of the same album are spread over the whole
 * queue.
 *
 * @param first The index of the song to start with.
 * @return The indices of the songs, in the order to play them in.
 */
fun List<Song>.spacedOrder(first: Int): List<Int> =
    SpacedShuffle(map { it.artists.firstOrNull()?.uid }, map { it.album.uid }).order(first)

/**
 * The "balanced shuffle" by Martin Fiedler (https://keyj.emphy.de/balanced-shuffle/), applied to
 * the albums of each artist and then to the artists. Songs that still ended up next to one of the
 * same artist or album are swapped with others afterwards.
 *
 * @param artists The artist of each song.
 * @param albums The album of each song.
 * @param random The source of randomness.
 */
class SpacedShuffle(
    private val artists: List<Any?>,
    private val albums: List<Any?>,
    private val random: Random = Random.Default,
) {
    /** Shuffle the songs, starting with the one at index [first]. */
    fun order(first: Int): List<Int> {
        val others = artists.indices.filter { it != first }
        val byArtist =
            others
                .groupBy { artists[it] }
                .values
                .map { songs ->
                    balance(songs.groupBy { albums[it] }.values.map { it.shuffled(random) })
                }
        val order = (listOf(first) + balance(byArtist)).toIntArray()
        separate(order)
        return order.toList()
    }

    /**
     * Merge groups of songs, so that the songs of each group are spread evenly. Every group is
     * stretched to the length of the longest one, and then the groups are read side by side.
     */
    private fun balance(groups: List<List<Int>>): List<Int> {
        if (groups.size < 2) return groups.flatten()
        val length = groups.maxOf { it.size }
        // Each song along with the number of its group.
        val columns = List(length) { mutableListOf<Pair<Int, Int>>() }
        groups.forEachIndexed { group, songs ->
            stretch(songs.size, length).forEachIndexed { i, column ->
                columns[column].add(group to songs[i])
            }
        }
        val merged = mutableListOf<Int>()
        var lastGroup = -1
        for (column in columns) {
            column.shuffle(random)
            if (column.size > 1 && column.first().first == lastGroup) {
                column.add(column.removeAt(0))
            }
            column.mapTo(merged) { it.second }
            column.lastOrNull()?.let { lastGroup = it.first }
        }
        return merged
    }

    /** Pick [count] of [length] places at roughly even distances, in ascending order. */
    private fun stretch(count: Int, length: Int): List<Int> {
        // Only accurate if few places are picked, so pick the ones to leave out otherwise.
        val isInverted = count > length / 2
        var segments = if (isInverted) length - count else count
        val picked = BooleanArray(length)
        val offset = random.nextInt(length)
        var start = 0
        while (segments > 0) {
            val left = length - start
            val ideal = left.toDouble() / segments
            val size =
                (ideal * random.nextDouble(1 - NOISE, 1 + NOISE))
                    .roundToInt()
                    .coerceIn(1, left - segments + 1)
            picked[(start + offset) % length] = true
            start += size
            segments--
        }
        return picked.indices.filter { picked[it] != isInverted }
    }

    /** Swap songs that are next to a similar one with others nearby, if that helps. */
    private fun separate(order: IntArray) {
        for (at in 1 until order.size) {
            if (clash(order, at) == 0) continue
            for (distance in 1..MAX_SWAP_DISTANCE) {
                if (trySwap(order, at, at + distance) || trySwap(order, at, at - distance)) break
            }
        }
    }

    /** Swap two songs if fewer similar songs are next to each other then. */
    private fun trySwap(order: IntArray, a: Int, b: Int): Boolean {
        // The first song is already playing.
        if (b !in 1..order.lastIndex) return false
        val places = setOf(a, a + 1, b, b + 1)
        val before = places.sumOf { clash(order, it) }
        order.swap(a, b)
        if (places.sumOf { clash(order, it) } < before) return true
        order.swap(a, b)
        return false
    }

    /** How similar the song at a place is to the one before it. */
    private fun clash(order: IntArray, at: Int): Int {
        if (at !in 1..order.lastIndex) return 0
        val song = order[at]
        val previous = order[at - 1]
        val artist = if (artists[song] == artists[previous]) 2 else 0
        val album = if (albums[song] == albums[previous]) 1 else 0
        return artist + album
    }

    private fun IntArray.swap(a: Int, b: Int) {
        val song = this[a]
        this[a] = this[b]
        this[b] = song
    }

    private companion object {
        /** How much the distance between the songs of a group varies. */
        const val NOISE = 0.1

        /** How far away to look for a song to swap with. */
        const val MAX_SWAP_DISTANCE = 100
    }
}
