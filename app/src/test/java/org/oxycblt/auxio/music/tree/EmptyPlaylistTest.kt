/*
 * Copyright (c) 2026 Auxio Project
 * EmptyPlaylistTest.kt is part of Auxio.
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
import org.oxycblt.musikr.playlist.ImportedPlaylist

class EmptyPlaylistTest {
    private fun read(text: String) = PlaylistFolderImporter.emptyPlaylistOf(text)

    @Test
    fun onlyTags() {
        assertEquals(
            ImportedPlaylist("Road trip", listOf()),
            read("\uFEFF#EXTM3U\r\n#PLAYLIST: Road trip\r\n\r\n#MM-ID:12\r\n"),
        )
        assertEquals(ImportedPlaylist(null, listOf()), read("#EXTM3U\n#MM-ID:12\n"))
    }

    @Test
    fun songsOrNothing() {
        assertNull(read("#EXTM3U\nMusic/a.mp3\n"))
        assertNull(read(""))
        assertNull(read("\n\n"))
    }
}
