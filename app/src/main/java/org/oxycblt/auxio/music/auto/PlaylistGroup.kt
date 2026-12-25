/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistGroup.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.auto

import androidx.annotation.StringRes
import org.oxycblt.auxio.R
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.covers.CoverCollection
import org.oxycblt.musikr.tag.Name

/**
 * A folder at the top of the playlist tab that gathers the playlists of one [Kind]. It is not
 * stored anywhere, has no songs and cannot be edited. The playlists in it are still top-level
 * playlists.
 *
 * @param kind The [Kind] of playlist gathered here.
 * @param name The name to show for the folder.
 * @param size The amount of playlists in the folder.
 */
class PlaylistGroup(val kind: Kind, override val name: Name.Known, val size: Int) : Playlist {
    override val uid = kind.uid
    override val songs = listOf<Song>()
    override val durationMs = 0L
    override val covers = CoverCollection.from(listOf())

    override fun hashCode() = 31 * (31 * kind.hashCode() + name.hashCode()) + size

    override fun equals(other: Any?) =
        other is PlaylistGroup && kind == other.kind && name == other.name && size == other.size

    override fun toString() = "PlaylistGroup(kind=$kind, size=$size)"

    /**
     * The kinds of playlist that can be gathered in a folder.
     *
     * @param uid The fixed [Music.UID] of the folder.
     * @param nameRes The string resource of the folder's name.
     */
    enum class Kind(val uid: Music.UID, @StringRes val nameRes: Int) {
        AUTO(fixedPlaylistUid(101), R.string.set_auto_playlists),
        SMART(fixedPlaylistUid(102), R.string.lbl_smart_playlists),
    }
}

/** Get the [Music.UID] of a playlist that is built into the app. */
internal fun fixedPlaylistUid(index: Int) =
    requireNotNull(
        Music.UID.fromString(
            "uap00000000-0000-4000-8000-${index.toString().padStart(12, '0')}",
        ),
    ) {
        "Invalid automatic playlist UID"
    }
