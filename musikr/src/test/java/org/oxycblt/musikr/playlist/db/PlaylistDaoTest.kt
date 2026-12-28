/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistDaoTest.kt is part of Auxio.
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

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.oxycblt.musikr.Music
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistDaoTest {
    private val database =
        Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                PlaylistDatabase::class.java,
            )
            .build()
    private val dao = database.playlistDao()

    @After
    fun close() {
        database.close()
    }

    @Test
    fun replacePlaylistSongs_keepsMissing() = runTest {
        val playlist = Music.UID.auxio(Music.UID.Item.PLAYLIST)
        val other = Music.UID.auxio(Music.UID.Item.PLAYLIST)
        val (a, b, c, d) = List(4) { Music.UID.auxio(Music.UID.Item.SONG) }
        dao.insertPlaylist(
            RawPlaylist(
                PlaylistInfo(playlist, "1"),
                listOf(a, b, c, a, d).map { PlaylistSong(it) },
            ),
        )
        dao.insertPlaylist(RawPlaylist(PlaylistInfo(other, "2"), listOf(PlaylistSong(c))))

        // Take d out while b is missing.
        dao.replacePlaylistSongs(playlist) { stored ->
            assertEquals(listOf(a, b, c, a, d), stored)
            keepMissing(stored, listOf(a, c, a)) { uid -> uid.takeIf { it != b } }
        }

        assertEquals(listOf(a, b, c, a), dao.readRefs(playlist))
        assertEquals(listOf(c), dao.readRefs(other))
        val read = dao.readRawPlaylists().first { it.playlistInfo.playlistUid == playlist }
        assertEquals(listOf(a, b, c, a), read.songs.map { it.songUid })
    }

    @Test
    fun moveSongs_keepsPlaces() = runTest {
        val playlist = Music.UID.auxio(Music.UID.Item.PLAYLIST)
        val other = Music.UID.auxio(Music.UID.Item.PLAYLIST)
        val (a, b, c, new) = List(4) { Music.UID.auxio(Music.UID.Item.SONG) }
        dao.insertPlaylist(
            RawPlaylist(PlaylistInfo(playlist, "1"), listOf(a, b, a, c).map { PlaylistSong(it) }),
        )
        dao.insertPlaylist(RawPlaylist(PlaylistInfo(other, "2"), listOf(PlaylistSong(b))))

        dao.moveSongs(mapOf(a to new))
        // Repeating it, as after an interrupted load, changes nothing.
        dao.moveSongs(mapOf(a to new))

        assertEquals(listOf(new, b, new, c), dao.readRefs(playlist))
        assertEquals(listOf(b), dao.readRefs(other))
        val read = dao.readRawPlaylists().first { it.playlistInfo.playlistUid == playlist }
        assertEquals(listOf(new, b, new, c), read.songs.map { it.songUid })
    }
}
