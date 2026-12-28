/*
 * Copyright (c) 2026 Auxio Project
 * SongMovesTest.kt is part of Auxio.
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

import org.junit.Assert.assertEquals
import org.junit.Test
import org.oxycblt.musikr.Music

class SongMovesTest {
    private val a = uid('a')
    private val b = uid('b')
    private val c = uid('c')

    private fun uid(id: Char) =
        requireNotNull(Music.UID.fromString("uas00000000-0000-0000-0000-00000000000$id"))

    private fun song(path: String, uid: Music.UID, durationMs: Long = 200_000) =
        KnownSong(path, uid, durationMs)

    private fun moves(known: List<KnownSong>, vararg current: KnownSong) =
        findSongMoves(known, current.toList())

    @Test
    fun retagged() {
        val known = listOf(song("1", a), song("2", b))
        assertEquals(mapOf(a to c), moves(known, song("1", c, 200_500), song("2", b)))
    }

    @Test
    fun unchangedOrNew() {
        val none = emptyMap<Music.UID, Music.UID>()
        assertEquals(none, moves(listOf(song("1", a)), song("1", a), song("2", b)))
        assertEquals(none, moves(emptyList(), song("1", a)))
    }

    @Test
    fun swappedNames() {
        val known = listOf(song("1", a), song("2", b))
        assertEquals(emptyMap<Music.UID, Music.UID>(), moves(known, song("1", b), song("2", a)))
    }

    @Test
    fun otherSongWithSameName() {
        val known = listOf(song("1", a))
        assertEquals(emptyMap<Music.UID, Music.UID>(), moves(known, song("1", b, 180_000)))
    }

    @Test
    fun oneOfTwoCopies() {
        val known = listOf(song("1", a), song("2", a))
        assertEquals(emptyMap<Music.UID, Music.UID>(), moves(known, song("1", b), song("2", a)))
        assertEquals(mapOf(a to b), moves(known, song("1", b), song("2", b)))
    }

    @Test
    fun chained() {
        assertEquals(mapOf(a to c, b to c), chainSongMoves(mapOf(a to b), mapOf(b to c)))
        assertEquals(mapOf(a to b), chainSongMoves(mapOf(a to b), mapOf()))
    }

    @Test
    fun chainedBackToTheStart() {
        assertEquals(mapOf(b to a), chainSongMoves(mapOf(a to b), mapOf(b to a)))
    }
}
