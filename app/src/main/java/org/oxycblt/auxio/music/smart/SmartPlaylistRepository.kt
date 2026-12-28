/*
 * Copyright (c) 2026 Auxio Project
 * SmartPlaylistRepository.kt is part of Auxio.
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

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.oxycblt.auxio.music.MusicSettings
import org.oxycblt.musikr.Library
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MutableLibrary
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.tag.Name
import org.oxycblt.musikr.tag.interpret.Naming
import timber.log.Timber as L

/**
 * Stores the smart playlists and adds them to a [Library]. Use the functions of
 * [org.oxycblt.auxio.music.MusicRepository] to change them, so that the rest of the app is updated.
 */
interface SmartPlaylistRepository {
    /** The saved smart playlists. Empty until [load] was called. */
    val saved: List<SavedSmartPlaylist>

    /**
     * Whether [saved] is what the database has. If this is false after [load], the database could
     * not be read, so an empty [saved] does not mean that there are no smart playlists.
     */
    val isLoaded: Boolean

    /** Read the smart playlists from the database, if that was not done yet. */
    suspend fun load()

    /** Add smart playlists, or replace the ones with the same [Music.UID]. */
    suspend fun save(playlists: List<SavedSmartPlaylist>)

    /**
     * Make the smart playlists part of a [MutableLibrary]. They can then be found, renamed and
     * deleted like any other playlist, while attempts to edit their songs are ignored.
     *
     * @param library The [MutableLibrary] to add them to. If it already has smart playlists, they
     *   are replaced with the current ones.
     */
    fun wrap(library: MutableLibrary): MutableLibrary

    /** Get the songs of a [Library] that match [rules], unsorted. */
    fun find(library: Library, rules: SmartRule.Group): List<Song>

    /** A [MutableLibrary] that smart playlists were added to. */
    interface Wrapped : MutableLibrary

    companion object {
        /** Create a [Music.UID] for a new smart playlist. */
        fun newUid(): Music.UID =
            requireNotNull(Music.UID.fromString("uap${UUID.randomUUID()}")) {
                "Invalid smart playlist UID"
            }
    }
}

@Singleton
class SmartPlaylistRepositoryImpl
@Inject
constructor(
    private val smartPlaylistDao: SmartPlaylistDao,
    private val musicSettings: MusicSettings,
) : SmartPlaylistRepository {
    private val mutex = Mutex()
    @Volatile
    override var isLoaded = false
        private set

    @Volatile
    override var saved = listOf<SavedSmartPlaylist>()
        private set

    private val matcher =
        SmartMatcher<Song> { song, field ->
            when (field) {
                // A song without a genre has a placeholder genre, which has no known name.
                SmartField.GENRE -> song.genres.mapNotNull { (it.name as? Name.Known)?.raw }
                SmartField.GROUPING -> song.groupings.mapNotNull { (it.name as? Name.Known)?.raw }
            }
        }

    override suspend fun load() = mutex.withLock { loadLocked() }

    override suspend fun save(playlists: List<SavedSmartPlaylist>) = mutex.withLock {
        loadLocked()
        // Otherwise this could replace playlists without knowing about them.
        check(isLoaded) { "The smart playlists could not be read" }
        smartPlaylistDao.insert(playlists)
        val changed = playlists.mapTo(mutableSetOf()) { it.uid }
        saved = saved.filter { it.uid !in changed } + playlists
    }

    private suspend fun loadLocked() {
        if (isLoaded) return
        try {
            saved = smartPlaylistDao.getAll()
            isLoaded = true
            L.d("Loaded ${saved.size} smart playlists")
        } catch (e: Exception) {
            L.e("Unable to load smart playlists")
            L.e(e.stackTraceToString())
        }
    }

    private suspend fun rename(uid: Music.UID, name: String) {
        saved.find { it.uid == uid }?.let { save(listOf(it.copy(name = name))) }
    }

    private suspend fun delete(uid: Music.UID) = mutex.withLock {
        smartPlaylistDao.delete(uid)
        saved = saved.filter { it.uid != uid }
    }

    override fun wrap(library: MutableLibrary): MutableLibrary {
        val inner = if (library is SmartLibrary) library.inner else library
        return SmartLibrary(inner, build(inner))
    }

    // The songs found in the current library, so that renaming a playlist or adding songs to one
    // does not check every song again.
    private class Results(val songs: Collection<Song>) {
        val byRules = ConcurrentHashMap<SmartRule.Group, List<Song>>()
    }

    @Volatile private var results = Results(listOf())

    private fun findCached(library: Library, rules: SmartRule.Group): List<Song> {
        var current = results
        if (current.songs !== library.songs) {
            current = Results(library.songs)
            results = current
        }
        return current.byRules.getOrPut(rules) { find(library, rules) }
    }

    override fun find(library: Library, rules: SmartRule.Group): List<Song> {
        val start = System.currentTimeMillis()
        val songs = matcher.filter(library.songs, rules)
        L.d("Found ${songs.size} songs in ${System.currentTimeMillis() - start}ms")
        return songs
    }

    private fun build(library: Library): List<SmartPlaylist> {
        val naming = if (musicSettings.intelligentSorting) Naming.intelligent() else Naming.simple()
        return saved.map { playlist ->
            val rules = SmartRuleJson.read(playlist.rules)
            SmartPlaylist(playlist.uid, naming.name(playlist.name, null), rules) {
                rules?.let { findCached(library, it) } ?: listOf()
            }
        }
    }

    /** A [MutableLibrary] with the [SmartPlaylist]s added to its playlists. */
    private inner class SmartLibrary(
        val inner: MutableLibrary,
        private val smartPlaylists: List<SmartPlaylist>,
    ) : MutableLibrary by inner, SmartPlaylistRepository.Wrapped {
        override val playlists = inner.playlists + smartPlaylists

        override fun findPlaylist(uid: Music.UID) =
            smartPlaylists.find { it.uid == uid } ?: inner.findPlaylist(uid)

        override fun findPlaylistByName(name: String) =
            inner.findPlaylistByName(name) ?: smartPlaylists.find { it.name.raw == name }

        override suspend fun renamePlaylist(playlist: Playlist, name: String): MutableLibrary {
            if (playlist !is SmartPlaylist) return inner.renamePlaylist(playlist, name)
            rename(playlist.uid, name)
            return inner
        }

        override suspend fun addToPlaylist(playlist: Playlist, songs: List<Song>) =
            if (playlist is SmartPlaylist) inner else inner.addToPlaylist(playlist, songs)

        override suspend fun rewritePlaylist(playlist: Playlist, songs: List<Song>) =
            if (playlist is SmartPlaylist) inner else inner.rewritePlaylist(playlist, songs)

        override suspend fun deletePlaylist(playlist: Playlist): MutableLibrary {
            if (playlist !is SmartPlaylist) return inner.deletePlaylist(playlist)
            delete(playlist.uid)
            return inner
        }
    }
}
