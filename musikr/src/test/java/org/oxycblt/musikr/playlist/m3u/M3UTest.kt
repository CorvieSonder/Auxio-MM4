/*
 * Copyright (c) 2025 Auxio Project
 * M3UTest.kt is part of Auxio.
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
 
package org.oxycblt.musikr.playlist.m3u

import android.content.Context
import android.os.storage.StorageManager
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.fs.Components
import org.oxycblt.musikr.fs.Path
import org.oxycblt.musikr.fs.Volume
import org.oxycblt.musikr.playlist.ExportConfig

class M3UTest {
    private val volume = mockk<Volume.Internal>()
    private val context =
        mockk<Context>(relaxed = true) {
            every { getSystemService(StorageManager::class.java) } returns mockk(relaxed = true)
        }
    private val m3u = M3U.from(context)

    private fun song(path: String) =
        mockk<Song>(relaxed = true) {
            every { this@mockk.path } returns Path(volume, Components.parseUnix(path))
        }

    private fun playlist(vararg songs: Song) =
        mockk<Playlist>(relaxed = true) { every { this@mockk.songs } returns songs.toList() }

    /** Write a playlist and get the paths in the file. */
    private fun write(playlist: Playlist, songs: Collection<Song>): List<String> {
        val stream = ByteArrayOutputStream()
        val directory = Path(volume, Components.parseUnix("Music"))
        val config = ExportConfig(absolute = false, windowsPaths = false)
        m3u.write(playlist, songs, stream, directory, config)
        return stream.toString("UTF-8").lines().filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    @Test
    fun write_ownSongs() {
        val playlist = playlist(song("Music/a.mp3"), song("Music/b.mp3"))
        assertEquals(listOf("./a.mp3", "./b.mp3"), write(playlist, playlist.songs))
    }

    @Test
    fun write_songsOfOtherPlaylists() {
        assertEquals(listOf("./a.mp3"), write(playlist(), listOf(song("Music/a.mp3"))))
    }
}
