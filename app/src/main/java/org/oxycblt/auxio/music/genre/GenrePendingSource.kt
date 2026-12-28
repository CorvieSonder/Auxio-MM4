/*
 * Copyright (c) 2026 Auxio Project
 * GenrePendingSource.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.genre

import javax.inject.Inject
import org.oxycblt.auxio.music.write.PendingTag
import org.oxycblt.auxio.music.write.PendingTagSource
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.metadata.TagEdit

/** Turns genres edited in the app into a TCON frame, joined with "; ". */
class GenrePendingSource @Inject constructor(private val genreDao: GenreDao) : PendingTagSource {
    override suspend fun pending() =
        genreDao.getUnwritten().map { row ->
            val genres =
                row.genres
                    .split(EditedGenres.SEPARATOR)
                    .filter { it.isNotEmpty() }
                    // Parentheses at the start of the frame are read as an ID3v1 genre number.
                    .sortedBy { it.startsWith("(") }
            val value = if (genres.isEmpty()) null else genres.joinToString(FILE_SEPARATOR)
            PendingTag(row.songUid, TagEdit(text = mapOf(FRAME_ID to value)), row.changedMs)
        }

    override suspend fun onFileWritten(uid: Music.UID, written: PendingTag?, fileMs: Long?) {
        genreDao.setWrittenFileMs(uid, fileMs)
        written?.let { genreDao.markWritten(uid, it.changedMs) }
    }

    private companion object {
        const val FRAME_ID = "TCON"
        const val FILE_SEPARATOR = "; "
    }
}
