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
import org.oxycblt.musikr.Genre
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.tag.Name

/**
 * Pick random songs to extend a queue with, matching a [seed] song as the [mode] asks for.
 *
 * @param mode The [QueueMode] to pick songs for.
 * @param seed The [Song] that the picked songs should be similar to.
 * @param exclude The songs that must not be picked.
 * @param count How many songs to pick. Fewer are returned if not enough songs match.
 * @param excludeTags The genres and moods that [QueueMode.DECADE_SHUFFLE] must not pick songs of.
 */
fun Collection<Song>.pickSimilar(
    mode: QueueMode,
    seed: Song,
    exclude: Set<Music.UID>,
    count: Int,
    excludeTags: Set<Music.UID> = emptySet(),
): List<Song> =
    when (mode) {
        QueueMode.EXTEND_BY_GENRE -> sharing(seed) { song -> song.genres.knownUids() }
        QueueMode.EXTEND_BY_ARTIST -> sharing(seed) { song -> song.artists.knownUids() }
        QueueMode.EXTEND_RANDOMLY -> this
        QueueMode.DECADE_SHUFFLE -> {
            val decade = seed.decade
            if (decade != null) filter { it.decade == decade && !it.hasAny(excludeTags) }
            else emptyList()
        }
        QueueMode.MOOD_SHUFFLE -> sharing(seed) { song -> song.moods.knownUids() }
        QueueMode.END_AFTER_SONG -> emptyList()
    }.pickRandom(exclude, count)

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

/**
 * Pick random songs that have any of the given genres.
 *
 * @param genres The genres to look for.
 * @return Every song that fits, in a random order.
 */
fun Collection<Song>.pickByGenres(genres: List<Genre>): List<Song> =
    filterByTags(genres.knownUids().toSet(), TagMatchMode.ANY) { song -> song.genres.knownUids() }
        .shuffled()

/** Whether a song has the tag that a mode goes by. */
fun QueueMode.fits(song: Song) =
    when (this) {
        QueueMode.DECADE_SHUFFLE -> song.decade != null
        QueueMode.MOOD_SHUFFLE -> song.moods.knownUids().isNotEmpty()
        else -> true
    }

private fun Song.hasAny(tags: Set<Music.UID>) =
    tags.isNotEmpty() && (genres.any { it.uid in tags } || moods.any { it.uid in tags })

private val Song.decade: Int?
    get() = date?.let { it.year / 10 }

// Songs without a tag all share the same placeholder, but that does not make them similar.
private fun List<Music>.knownUids() = filter { it.name is Name.Known }.map { it.uid }

private inline fun Collection<Song>.sharing(seed: Song, tagsOf: (Song) -> List<Music.UID>) =
    filterByTags(tagsOf(seed).toSet(), TagMatchMode.ANY, tagsOf)
