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
import org.oxycblt.auxio.music.retag.SongDataStore
import org.oxycblt.auxio.music.write.TagEditState
import org.oxycblt.auxio.music.write.TagEditStore
import org.oxycblt.auxio.music.write.TagFileWriter
import org.oxycblt.auxio.music.write.TagValues
import org.oxycblt.auxio.music.write.checkEdits
import org.oxycblt.auxio.music.write.editOf
import org.oxycblt.auxio.music.write.tagValueOf
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.SongFile
import timber.log.Timber as L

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
     * @param changes The change of each song, by song [Music.UID].
     * @return Every edited song and its genres after the change.
     */
    suspend fun save(changes: Map<Music.UID, Change>): Map<Music.UID, List<String>>

    /**
     * @param genres The new genres, or null to go back to the ones in the file.
     * @param file The genres in the file, as it was last read.
     * @param writable Whether the app can write into files of this format.
     */
    data class Change(val genres: List<String>?, val file: List<String>, val writable: Boolean)
}

@Singleton
class GenreRepositoryImpl
@Inject
constructor(private val genreDao: GenreDao, private val tagFileWriter: Lazy<TagFileWriter>) :
    GenreRepository, TagEditStore, SongDataStore {
    private val mutex = Mutex()
    @Volatile private var cached: Map<Music.UID, List<String>>? = null

    override suspend fun overrides() = mutex.withLock { loadLocked() }

    override fun isEdited(song: Song) = cached?.containsKey(song.uid) == true

    override suspend fun save(changes: Map<Music.UID, GenreRepository.Change>) = mutex.withLock {
        val now = System.currentTimeMillis()
        val stored = genreDao.getAll().associateBy { it.songUid }
        val removed = mutableListOf<Music.UID>()
        val edited = mutableListOf<EditedGenres>()
        for ((uid, change) in changes) {
            val state =
                editOf(
                    uid = uid,
                    existing = stored[uid]?.toState(),
                    change = change.genres?.let(::tagValueOf),
                    file = tagValueOf(change.file),
                    writable = change.writable,
                    nowMs = now,
                )
            if (state == null) {
                removed.add(uid)
            } else {
                // Keep the order that was chosen, which the state does not have.
                edited.add(rowOf(state, change.genres ?: state.value.toList()))
            }
        }
        remove(removed)
        if (edited.isNotEmpty()) {
            genreDao.insert(edited)
            tagFileWriter.get().flush()
        }
        reloadLocked()
    }

    override suspend fun checkFiles(
        files: Map<Music.UID, List<SongFile>>,
        loadStartMs: Long,
    ): TagEditStore.Result = mutex.withLock {
        val check =
            checkEdits(genreDao.getAll().map { it.toState() }, files, loadStartMs) { file ->
                tagValueOf(file.genres)
            }
        for (state in check.changed) {
            genreDao.setChecked(
                state.uid,
                state.changedMs,
                state.written,
                TagValues.encode(state.before),
            )
        }
        remove(check.removed.map { it.uid })
        if (check.removed.isNotEmpty()) {
            L.d("Removed ${check.removed.size} genre edits, ${check.fileWins} for newer files")
            reloadLocked()
        }
        TagEditStore.Result(
            fileWins = check.fileWins > 0,
            unwritten = check.changed.any { !it.written },
        )
    }

    override suspend fun moveSongs(moves: Map<Music.UID, Music.UID>) = mutex.withLock {
        moves.forEach { (old, new) -> genreDao.move(old, new) }
        remove(moves.keys.toList())
        reloadLocked()
        Unit
    }

    private fun rowOf(state: TagEditState, names: List<String>) =
        EditedGenres(
            songUid = state.uid,
            genres = names.joinToString(EditedGenres.SEPARATOR),
            fileWritten = state.written,
            changedMs = state.changedMs,
            fileValues = TagValues.encode(state.before),
            writtenFileMs = state.writtenFileMs,
        )

    private suspend fun remove(uids: List<Music.UID>) {
        // Older Android versions allow no more than 999 values in one query.
        uids.chunked(500).forEach { genreDao.delete(it) }
    }

    private suspend fun loadLocked() = cached ?: reloadLocked()

    private suspend fun reloadLocked(): Map<Music.UID, List<String>> =
        genreDao.getAll().associate { it.songUid to it.names() }.also { cached = it }
}
