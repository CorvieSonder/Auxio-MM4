/*
 * Copyright (c) 2026 Auxio Project
 * SongMoves.kt is part of Auxio.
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

import kotlin.math.abs
import org.oxycblt.musikr.Music

/**
 * Find the songs whose tags have changed since the last load, and with them their [Music.UID].
 *
 * @param known The song in each file as of the last load.
 * @param current The song in each file now.
 * @return The new [Music.UID] of each song, by its old one.
 */
fun findSongMoves(known: List<KnownSong>, current: List<KnownSong>): Map<Music.UID, Music.UID> {
    val knownByPath = known.associateBy { it.path }
    val currentUids = current.mapTo(mutableSetOf()) { it.uid }
    val moves = mutableMapOf<Music.UID, Music.UID>()
    for (song in current) {
        val old = knownByPath[song.path] ?: continue
        // If the old song still exists, then files were swapped or a copy was changed.
        if (old.uid == song.uid || old.uid in currentUids) continue
        // Changing tags does not change the length, so this is another song with the same name.
        if (abs(old.durationMs - song.durationMs) > MAX_DURATION_DIFFERENCE_MS) continue
        moves.putIfAbsent(old.uid, song.uid)
    }
    return moves
}

/**
 * Add new moves to earlier ones, so that every old [Music.UID] leads to the latest one.
 *
 * @param earlier The moves so far.
 * @param new The moves that happened after them, from [findSongMoves].
 * @return All moves together.
 */
fun chainSongMoves(
    earlier: Map<Music.UID, Music.UID>,
    new: Map<Music.UID, Music.UID>,
): Map<Music.UID, Music.UID> =
    (earlier.mapValues { (_, uid) -> new[uid] ?: uid } + new).filter { (old, uid) -> old != uid }

private const val MAX_DURATION_DIFFERENCE_MS = 1000
