/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistDocumentsTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.tree

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistDocumentsTest {
    private val documents =
        listOf(
            PlaylistDocument("1", "rock.m3u8", isFolder = false),
            PlaylistDocument("2", "Rock.m3u8", isFolder = false),
            PlaylistDocument("3", "Rock.m3u8", isFolder = true),
        )

    private fun find(name: String, isFolder: Boolean = false, used: Set<String> = setOf()) =
        PlaylistDocuments.findUnused(documents, name, isFolder, used)?.id

    @Test
    fun exactNameGoesFirst() {
        assertEquals("1", find("rock.m3u8"))
        assertEquals("2", find("Rock.m3u8"))
        assertEquals("1", find("ROCK.m3u8"))
    }

    @Test
    fun filesAndFoldersAreKeptApart() {
        assertEquals("3", find("rock.m3u8", isFolder = true))
        assertNull(find("Pop.m3u8"))
    }

    @Test
    fun nothingIsWrittenTwice() {
        // Two playlists whose names only differ in characters that files cannot have.
        assertEquals("1", find("Rock.m3u8", used = setOf("2")))
        assertNull(find("Rock.m3u8", used = setOf("1", "2")))
    }
}
