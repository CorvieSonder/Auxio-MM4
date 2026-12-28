/*
 * Copyright (c) 2026 Auxio Project
 * TagEditStore.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.write

import org.oxycblt.musikr.Music
import org.oxycblt.musikr.SongFile

/** Stores edits of one kind of tag, such as ratings or moods. */
interface TagEditStore {
    /**
     * Compare the stored edits with the files that were just read, and drop the ones that another
     * program has replaced since. See [outcomeOf].
     *
     * @param files The files of each song.
     * @param loadStartMs When reading the files began.
     */
    suspend fun checkFiles(files: Map<Music.UID, List<SongFile>>, loadStartMs: Long): Result

    /**
     * @param fileWins Whether edits were dropped, so that songs look different now.
     * @param unwritten Whether there may be edits to write into files.
     */
    data class Result(val fileWins: Boolean, val unwritten: Boolean)
}
