/*
 * Copyright (c) 2026 Auxio Project
 * SmartPlaylistRepositoryTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.smart

import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.oxycblt.auxio.music.MusicSettings
import org.oxycblt.musikr.Music

class SmartPlaylistRepositoryTest {
    private val rock = SavedSmartPlaylist(SmartPlaylistRepository.newUid(), "Rock", "{}", "12")

    private class FakeDao(vararg playlists: SavedSmartPlaylist) : SmartPlaylistDao {
        val rows = playlists.toMutableList()
        var isBroken = false

        override suspend fun getAll(): List<SavedSmartPlaylist> {
            if (isBroken) throw IOException("Cannot be read")
            return rows.toList()
        }

        override suspend fun insert(playlists: List<SavedSmartPlaylist>) {
            rows.removeAll { row -> playlists.any { it.uid == row.uid } }
            rows.addAll(playlists)
        }

        override suspend fun delete(uid: Music.UID) {
            rows.removeAll { it.uid == uid }
        }
    }

    // Not used by what is tested here.
    private val settings =
        Proxy.newProxyInstance(
            MusicSettings::class.java.classLoader,
            arrayOf(MusicSettings::class.java),
        ) { _, method, _ ->
            error("Unexpected call of ${method.name}")
        } as MusicSettings

    @Test
    fun load_tellsNoneFromUnreadable() = runBlocking {
        val empty = SmartPlaylistRepositoryImpl(FakeDao(), settings)
        assertFalse(empty.isLoaded)
        empty.load()
        assertTrue(empty.isLoaded)

        val dao = FakeDao(rock).apply { isBroken = true }
        val repository = SmartPlaylistRepositoryImpl(dao, settings)
        repository.load()
        assertFalse(repository.isLoaded)
        assertEquals(listOf<SavedSmartPlaylist>(), repository.saved)

        // The next load tries again.
        dao.isBroken = false
        repository.load()
        assertTrue(repository.isLoaded)
        assertEquals(listOf(rock), repository.saved)
    }

    @Test
    fun save_changesNothingIfUnreadable() {
        val dao = FakeDao(rock).apply { isBroken = true }
        val repository = SmartPlaylistRepositoryImpl(dao, settings)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.save(listOf(rock.copy(name = "Pop", mmId = null))) }
        }
        assertEquals(listOf(rock), dao.rows)
    }
}
