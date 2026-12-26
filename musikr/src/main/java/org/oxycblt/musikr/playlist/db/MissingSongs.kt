/*
 * Copyright (c) 2026 Auxio Project
 * MissingSongs.kt is part of Auxio.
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
 
package org.oxycblt.musikr.playlist.db

import org.oxycblt.musikr.Music

/**
 * Put the entries of a stored playlist whose songs are not in the library, for example because
 * their storage is not mounted, back into a new version of the playlist. Each one goes after the
 * song that it came after before.
 *
 * @param stored The UIDs that the playlist holds now.
 * @param songs The UIDs of the songs that the playlist should hold.
 * @param find Get the UID of the song in the library that a stored UID stands for, or null if there
 *   is none.
 * @return [songs] with the missing entries added.
 */
internal fun keepMissing(
    stored: List<Music.UID>,
    songs: List<Music.UID>,
    find: (Music.UID) -> Music.UID?,
): List<Music.UID> {
    val counts = songs.groupingBy { it }.eachCount()
    val seen = mutableMapOf<Music.UID, Int>()
    // The songs to add after each song, which is told apart from other copies of it by its number.
    // Null is the start of the playlist.
    val missing = mutableMapOf<Pair<Music.UID, Int>?, MutableList<Music.UID>>()
    var previous: Pair<Music.UID, Int>? = null
    for (uid in stored) {
        val found = find(uid) ?: uid.takeIf { it in counts }
        if (found == null) {
            missing.getOrPut(previous) { mutableListOf() }.add(uid)
            continue
        }
        val number = seen.getOrDefault(found, 0) + 1
        seen[found] = number
        // Songs that were taken out cannot be used, so stay with the one before.
        if (number <= counts.getOrDefault(found, 0)) {
            previous = found to number
        }
    }
    if (missing.isEmpty()) {
        return songs
    }

    seen.clear()
    return buildList {
        addAll(missing[null].orEmpty())
        for (uid in songs) {
            add(uid)
            val number = seen.getOrDefault(uid, 0) + 1
            seen[uid] = number
            addAll(missing[uid to number].orEmpty())
        }
    }
}
