/*
 * Copyright (c) 2026 Auxio Project
 * TypedGenreTest.kt is part of Auxio.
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

import org.junit.Assert.assertEquals
import org.junit.Test

class TypedGenreTest {
    private fun of(
        typed: String,
        genres: List<String>,
        onAll: List<String> = listOf(),
        hasTapped: Boolean = false,
    ) = TypedGenre.of(typed, genres, onAll, hasTapped)

    @Test
    fun of_empty_ignores() {
        assertEquals(TypedGenre.IGNORE, of("", listOf("Rock")))
    }

    @Test
    fun of_newName_adds() {
        assertEquals(TypedGenre.ADD, of("Jazz", listOf("Rock")))
        assertEquals(TypedGenre.ADD, of("Jazz", listOf()))
    }

    @Test
    fun of_newNameAfterTap_adds() {
        assertEquals(TypedGenre.ADD, of("Rockabilly", listOf("Rock"), hasTapped = true))
    }

    @Test
    fun of_partOfGenre_isUnclear() {
        assertEquals(TypedGenre.UNCLEAR, of("roc", listOf("Rock"), onAll = listOf("Rock")))
        assertEquals(TypedGenre.UNCLEAR, of("Rock", listOf("Hard Rock")))
    }

    @Test
    fun of_partOfGenreAfterTap_ignores() {
        assertEquals(TypedGenre.IGNORE, of("ro", listOf("Rock"), hasTapped = true))
    }

    @Test
    fun of_genreOfAllSongs_ignores() {
        assertEquals(TypedGenre.IGNORE, of("rock", listOf("Rock"), onAll = listOf("Rock")))
    }

    @Test
    fun of_genreOfSomeSongs_isUnclear() {
        assertEquals(TypedGenre.UNCLEAR, of("rock", listOf("Rock", "Pop"), onAll = listOf("Pop")))
    }
}
