/*
 * Copyright (c) 2026 Auxio Project
 * SongMover.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.retag

import javax.inject.Inject
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MutableLibrary
import org.oxycblt.musikr.SongFile
import org.oxycblt.musikr.fs.Path
import org.oxycblt.musikr.fs.Volume
import timber.log.Timber as L

/** Moves everything that is stored about a song along when its tags change. */
interface SongMover {
    /**
     * Move the data of every song that has another [Music.UID] than at the last load.
     *
     * @param library The library that was just loaded from the files.
     * @return The result, or null if no song has moved.
     */
    suspend fun moveChangedSongs(library: MutableLibrary): Result?

    /**
     * @param library The library with its playlists updated.
     * @param moves The new [Music.UID] of each song that has moved, by its old one.
     */
    data class Result(val library: MutableLibrary, val moves: Map<Music.UID, Music.UID>)
}

class SongMoverImpl
@Inject
constructor(
    private val knownSongDao: KnownSongDao,
    private val stores: Set<@JvmSuppressWildcards SongDataStore>,
) : SongMover {
    override suspend fun moveChangedSongs(library: MutableLibrary): SongMover.Result? {
        val known = knownSongDao.getAll()
        val current = library.files().values.flatten().map { it.toKnownSong() }
        val moves = findSongMoves(known, current)
        var result: SongMover.Result? = null
        if (moves.isNotEmpty()) {
            L.d("Moving the data of ${moves.size} songs with new tags")
            stores.forEach { it.moveSongs(moves) }
            result = SongMover.Result(library.withMovedSongs(moves), moves)
        }
        // Last, so that all of this is repeated if it does not finish. Files that are missing stay
        // known, as they may be back later, such as on a memory card.
        val changed = current - known.toSet()
        if (changed.isNotEmpty()) {
            knownSongDao.insert(changed)
        }
        return result
    }

    private fun SongFile.toKnownSong() = KnownSong(path.toKey(), uid, durationMs)

    /** A form of the path that does not depend on the language, unlike [Path.resolve]. */
    private fun Path.toKey(): String {
        val volume =
            when (val volume = volume) {
                is Volume.Internal -> "internal"
                is Volume.External -> volume.id
                is Volume.ThirdParty -> volume.uri.toString()
            }
        return "$volume/${components.unixString}"
    }
}
