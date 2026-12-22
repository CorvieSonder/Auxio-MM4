/*
 * Copyright (c) 2026 Auxio Project
 * TagFilter.kt is part of Auxio.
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
 
package org.oxycblt.auxio.search

import org.oxycblt.musikr.Library
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Song

/** The kinds of tag that can be picked in the search view. Only one is used at a time. */
enum class TagType {
    GENRES,
    MOODS;

    /** All tags of this type in the library. */
    fun allIn(library: Library): Collection<MusicParent> =
        when (this) {
            GENRES -> library.genres
            MOODS -> library.moods
        }

    /** The tags of this type that a song has. */
    fun of(song: Song): List<MusicParent> =
        when (this) {
            GENRES -> song.genres
            MOODS -> song.moods
        }
}

/**
 * The tags picked in the search view.
 *
 * @param type The type of every picked tag.
 * @param picked The [Music.UID]s of the picked tags. UIDs stay valid when the library is reloaded.
 * @param mode How the picked tags are combined.
 */
data class TagFilter(
    val type: TagType = TagType.GENRES,
    val picked: Set<Music.UID> = emptySet(),
    val mode: TagMatchMode = TagMatchMode.ALL,
) {
    /** Whether any tag is picked. */
    val isActive: Boolean
        get() = picked.isNotEmpty()

    /** Get the songs in the library that match this filter. */
    fun songsIn(library: Library): List<Song> =
        library.songs.filterByTags(picked, mode) { song -> type.of(song).map { it.uid } }
}
