/*
 * Copyright (c) 2026 Auxio Project
 * GenreRepository.kt is part of Auxio.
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

import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.oxycblt.auxio.music.write.TagFileWriter
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song

/** Keeps the genres of songs that were edited in the app. These replace the tagged genres. */
interface GenreRepository {
    /**
     * Get every edited song and its genres.
     *
     * @return The genres of each edited song, by song [Music.UID].
     */
    suspend fun overrides(): Map<Music.UID, List<String>>

    /**
     * Whether the genres of a [Song] were edited in the app. Only valid after [overrides] was
     * called once, which happens when music is loaded.
     */
    fun isEdited(song: Song): Boolean

    /**
     * Save edited genres.
     *
     * @param changes The new genres of each song, by song [Music.UID]. Null resets a song to the
     *   genres in its file.
     * @return Every edited song and its genres after the change.
     */
    suspend fun save(changes: Map<Music.UID, List<String>?>): Map<Music.UID, List<String>>
}

@Singleton
class GenreRepositoryImpl
@Inject
constructor(private val genreDao: GenreDao, private val tagFileWriter: Lazy<TagFileWriter>) :
    GenreRepository {
    private val mutex = Mutex()
    @Volatile private var cached: Map<Music.UID, List<String>>? = null

    override suspend fun overrides() = mutex.withLock { loadLocked() }

    override fun isEdited(song: Song) = cached?.containsKey(song.uid) == true

    override suspend fun save(changes: Map<Music.UID, List<String>?>) = mutex.withLock {
        val current = loadLocked().toMutableMap()
        val now = System.currentTimeMillis()
        val reset = changes.filterValues { it == null }.keys.toList()
        val edited = changes.mapNotNull { (uid, genres) -> genres?.let { uid to it } }
        if (reset.isNotEmpty()) {
            genreDao.delete(reset)
            reset.forEach { current.remove(it) }
        }
        if (edited.isNotEmpty()) {
            genreDao.insert(
                edited.map { (uid, genres) ->
                    EditedGenres(uid, genres.joinToString(EditedGenres.SEPARATOR), false, now)
                },
            )
            current.putAll(edited)
            tagFileWriter.get().flush()
        }
        current.also { cached = it }
    }

    private suspend fun loadLocked(): Map<Music.UID, List<String>> =
        cached
            ?: genreDao
                .getAll()
                .associate { row ->
                    row.songUid to
                        row.genres.split(EditedGenres.SEPARATOR).filter { it.isNotEmpty() }
                }
                .also { cached = it }
}
