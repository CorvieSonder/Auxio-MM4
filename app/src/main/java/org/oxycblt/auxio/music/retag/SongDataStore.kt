/*
 * Copyright (c) 2026 Auxio Project
 * SongDataStore.kt is part of Auxio.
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

import org.oxycblt.musikr.Music

/** Stores something about songs by their [Music.UID], such as ratings or play counts. */
interface SongDataStore {
    /**
     * Keep the data of songs whose tags have changed, and with them their [Music.UID]. May be
     * called again with the same songs if the app was closed in between.
     *
     * @param moves The new [Music.UID] of each song, by its old one. If there is data for the new
     *   one already, that stays.
     */
    suspend fun moveSongs(moves: Map<Music.UID, Music.UID>)
}
