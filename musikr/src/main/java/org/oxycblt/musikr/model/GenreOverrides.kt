/*
 * Copyright (c) 2026 Auxio Project
 * GenreOverrides.kt is part of Auxio.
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
 
package org.oxycblt.musikr.model

import org.oxycblt.musikr.Interpretation
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.tag.Name
import org.oxycblt.musikr.tag.Placeholder
import org.oxycblt.musikr.tag.interpret.PreGenre
import org.oxycblt.musikr.tag.interpret.PreSong

/**
 * Replace the genres of this [PreSong] with the ones in [overrides], if there are any for it. A
 * song left without genres goes under the unknown genre, like a file without a genre tag.
 */
internal fun PreSong.withGenreOverride(
    overrides: Map<Music.UID, List<String>>,
    interpretation: Interpretation,
): PreSong {
    val genres = overrides[v363Uid] ?: return this
    val names = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    return copy(
        preGenres =
            names
                .map { PreGenre(interpretation.naming.name(it, null, Placeholder.GENRE), it) }
                .ifEmpty { listOf(PreGenre(Name.Unknown(Placeholder.GENRE), null)) },
    )
}
