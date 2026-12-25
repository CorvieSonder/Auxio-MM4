/*
 * Copyright (c) 2026 Auxio Project
 * SmartPlaylist.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.smart

import org.oxycblt.auxio.music.auto.AutoPlaylist
import org.oxycblt.auxio.music.auto.PlaylistGroup
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.covers.CoverCollection
import org.oxycblt.musikr.tag.Name

/**
 * A [Playlist] that always holds the songs that match its rules. Its songs cannot be edited.
 *
 * @param rules The rules, or null if they were saved by a newer version and cannot be read. The
 *   playlist is empty then.
 * @param findSongs Finds the songs that match the rules. Only called when they are needed.
 */
class SmartPlaylist(
    override val uid: Music.UID,
    override val name: Name.Known,
    val rules: SmartRule.Group?,
    findSongs: () -> List<Song>,
) : Playlist {
    override val songs by lazy(findSongs)
    override val durationMs by lazy { songs.sumOf { it.durationMs } }
    override val covers by lazy { CoverCollection.from(songs.mapNotNull { it.cover }) }

    override fun hashCode() = 31 * (31 * uid.hashCode() + name.hashCode()) + rules.hashCode()

    override fun equals(other: Any?) =
        other is SmartPlaylist &&
            uid == other.uid &&
            name == other.name &&
            rules == other.rules &&
            songs == other.songs

    override fun toString() = "SmartPlaylist(uid=$uid, name=$name)"
}

/** Whether the songs of this [Playlist] are chosen by the app, so that they cannot be edited. */
val Playlist.isFilledByApp: Boolean
    get() = this is AutoPlaylist || this is SmartPlaylist || this is PlaylistGroup
