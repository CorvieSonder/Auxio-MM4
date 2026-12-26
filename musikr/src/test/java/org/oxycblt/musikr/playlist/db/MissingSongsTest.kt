/*
 * Copyright (c) 2026 Auxio Project
 * MissingSongsTest.kt is part of Auxio.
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

import org.junit.Assert.assertEquals
import org.junit.Test
import org.oxycblt.musikr.Music

class MissingSongsTest {
    private val uids = ('a'..'z').associateWith { Music.UID.auxio(Music.UID.Item.SONG) }

    /** Upper case letters stand for songs that are not in the library. */
    private fun keep(
        stored: String,
        songs: String,
        find: (Music.UID) -> Music.UID? = { it },
    ): String {
        val names = uids.entries.associate { (name, uid) -> uid to name }
        val missing = stored.filter { it.isUpperCase() }.map { uids.getValue(it.lowercaseChar()) }
        val kept =
            keepMissing(
                stored.map { uids.getValue(it.lowercaseChar()) },
                songs.map { uids.getValue(it.lowercaseChar()) },
            ) {
                if (it in missing) null else find(it)
            }
        return kept
            .map { if (it in missing) names.getValue(it).uppercaseChar() else names.getValue(it) }
            .joinToString("")
    }

    @Test
    fun nothingMissing() {
        assertEquals("ac", keep("abc", "ac"))
        assertEquals("", keep("abc", ""))
    }

    @Test
    fun missingStays() {
        assertEquals("Abc", keep("Abc", "bc"))
        assertEquals("aBCd", keep("aBCd", "ad"))
        assertEquals("abC", keep("abC", "ab"))
    }

    @Test
    fun neighborRemoved() {
        assertEquals("aCd", keep("abCd", "ad"))
        assertEquals("Bc", keep("aBc", "c"))
    }

    @Test
    fun everythingRemoved() {
        assertEquals("BD", keep("aBcD", ""))
    }

    @Test
    fun newOrder() {
        assertEquals("dcaB", keep("aBcd", "dca"))
    }

    @Test
    fun songsAdded() {
        assertEquals("aBxc", keep("aBc", "axc"))
    }

    @Test
    fun copies() {
        assertEquals("abaCd", keep("abaCd", "abad"))
        assertEquals("aCbd", keep("aCbad", "abd"))
        assertEquals("abCd", keep("abaCd", "abd"))
    }

    @Test
    fun missingSongIsWanted() {
        // It is no longer in the library, but was when the list was made.
        assertEquals("aB", keep("aB", "ab"))
    }

    @Test
    fun olderUid() {
        // x is an older UID of a.
        val older = { uid: Music.UID -> if (uid == uids['x']) uids['a'] else uid }
        assertEquals("aBc", keep("xBc", "ac", older))
    }
}
