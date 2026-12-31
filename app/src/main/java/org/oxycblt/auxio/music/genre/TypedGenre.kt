/*
 * Copyright (c) 2026 Auxio Project
 * TypedGenre.kt is part of Auxio.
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

/**
 * What to do with text that is still in the text field when the genres are saved. The field finds
 * genres and adds new ones, so the text can mean both.
 */
enum class TypedGenre {
    /** There is nothing to add. */
    IGNORE,

    /** It is a new genre. */
    ADD,

    /** It could be a new genre or a search, only the user knows. */
    UNCLEAR;

    companion object {
        /**
         * Find out what the text means.
         *
         * @param typed The text, without spaces around it.
         * @param genres The names of all genres that can be found.
         * @param onAll The names of the genres that all songs have by now.
         * @param hasTapped Whether a genre was tapped since the text was started, which means that
         *   the text was used to find it.
         */
        fun of(
            typed: String,
            genres: Collection<String>,
            onAll: Collection<String>,
            hasTapped: Boolean,
        ) =
            when {
                typed.isEmpty() -> IGNORE
                genres.none { it.contains(typed, ignoreCase = true) } -> ADD
                onAll.any { it.equals(typed, ignoreCase = true) } -> IGNORE
                hasTapped -> IGNORE
                else -> UNCLEAR
            }
    }
}
