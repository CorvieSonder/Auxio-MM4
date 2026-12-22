/*
 * Copyright (c) 2026 Auxio Project
 * SongPicker.kt is part of Auxio.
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

import org.oxycblt.auxio.search.TagMatchMode
import org.oxycblt.auxio.search.filterByTags
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song

/**
 * Pick random songs to extend a queue with, matching a [seed] song as the [mode] asks for. If too
 * few songs match, the rest is picked from all songs.
 *
 * @param mode The [QueueMode] to pick songs for.
 * @param seed The [Song] that the picked songs should be similar to.
 * @param exclude The songs that must not be picked.
 * @param count How many songs to pick. Fewer are returned if there are not enough songs.
 */
fun Collection<Song>.pickSimilar(
    mode: QueueMode,
    seed: Song,
    exclude: Set<Music.UID>,
    count: Int,
): List<Song> {
    val similar =
        when (mode) {
            QueueMode.EXTEND_BY_GENRE -> sharing(seed) { song -> song.genres.map { it.uid } }
            QueueMode.EXTEND_BY_ARTIST -> sharing(seed) { song -> song.artists.map { it.uid } }
            QueueMode.EXTEND_RANDOMLY,
            QueueMode.END_AFTER_SONG -> emptyList()
        }
    val picked = similar.pickRandom(exclude, count)
    if (picked.size == count) return picked
    return picked + pickRandom(exclude + picked.map { it.uid }, count - picked.size)
}

/**
 * Pick random songs.
 *
 * @param exclude The songs that must not be picked.
 * @param count How many songs to pick. Fewer are returned if there are not enough songs.
 */
fun Collection<Song>.pickRandom(exclude: Set<Music.UID>, count: Int): List<Song> = filter {
    it.uid !in exclude
}
    .shuffled()
    .take(count)

private inline fun Collection<Song>.sharing(seed: Song, tagsOf: (Song) -> List<Music.UID>) =
    filterByTags(tagsOf(seed).toSet(), TagMatchMode.ANY, tagsOf)
