/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistType.kt is part of Auxio.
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
 
package org.oxycblt.auxio.home

import org.oxycblt.auxio.music.auto.AutoPlaylist
import org.oxycblt.auxio.music.tree.PlaylistTreeRepository
import org.oxycblt.musikr.Playlist

/**
 * The types of playlist that can be shown or hidden in the playlist tab.
 *
 * @param key The name the type is saved under. Must never change.
 */
enum class PlaylistType(val key: String) {
    /** Playlists filled by the app, see [AutoPlaylist]. */
    AUTO("auto"),
    /** Playlists that also contain the songs of the playlists inside them. */
    LIBRARY("library"),
    /** Every other playlist. */
    NORMAL("normal");

    companion object {
        /** Get the type of a [playlist]. */
        fun of(playlist: Playlist, playlistTreeRepository: PlaylistTreeRepository) =
            when {
                playlist is AutoPlaylist -> AUTO
                playlistTreeRepository.isLibrary(playlist) -> LIBRARY
                else -> NORMAL
            }
    }
}
