/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistIdsTest.kt is part of Auxio.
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
import org.junit.Test

class PlaylistIdsTest {
    @Test
    fun writeAndRead() {
        val ids =
            PlaylistIds(
                auxioId = "a",
                auxioParent = "b",
                mmId = 1,
                mmParent = 2,
                baseName = "Old name",
                base = listOf("/music/a.mp3\t1000\tTitle\tArtist\tAlbum", "/music/b.mp3"),
                library = true,
                changeId = "c",
                appliedId = "d",
            )
        assertEquals(ids, PlaylistIds.parse("#EXTM3U\n/music/a.mp3\n" + ids.toLines()))
    }

    @Test
    fun emptyBaseIsNotMissing() {
        val ids = PlaylistIds(auxioId = "a", baseName = "P", base = listOf())
        assertEquals(ids, PlaylistIds.parse(ids.toLines()))
    }

    @Test
    fun withoutIds() {
        assertEquals(PlaylistIds(), PlaylistIds.parse("#EXTM3U\n#PLAYLIST:P\n/music/a.mp3\n"))
    }
}
