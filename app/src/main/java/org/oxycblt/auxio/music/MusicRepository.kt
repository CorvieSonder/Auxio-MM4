/*
 * Copyright (c) 2023 Auxio Project
 * MusicRepository.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music

import android.content.Context
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.oxycblt.auxio.image.covers.SettingCovers
import org.oxycblt.auxio.music.MusicRepository.IndexingWorker
import org.oxycblt.auxio.music.genre.GenreRepository
import org.oxycblt.auxio.music.locations.LocationMode
import org.oxycblt.auxio.music.mood.MoodRepository
import org.oxycblt.auxio.music.retag.SongMover
import org.oxycblt.auxio.music.retag.chainSongMoves
import org.oxycblt.auxio.music.shim.WriteOnlyMutableCache
import org.oxycblt.auxio.music.tags.moodsIn
import org.oxycblt.auxio.music.tags.moodsOf
import org.oxycblt.auxio.music.write.NameChange
import org.oxycblt.auxio.music.write.TagEditStore
import org.oxycblt.auxio.music.write.TagFileWriter
import org.oxycblt.musikr.Config
import org.oxycblt.musikr.IndexingProgress
import org.oxycblt.musikr.Interpretation
import org.oxycblt.musikr.Library
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Musikr
import org.oxycblt.musikr.MutableLibrary
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.Storage
import org.oxycblt.musikr.cache.MutableCache
import org.oxycblt.musikr.fs.Format
import org.oxycblt.musikr.fs.mediastore.MediaStore
import org.oxycblt.musikr.fs.saf.SAF
import org.oxycblt.musikr.playlist.db.StoredPlaylists
import org.oxycblt.musikr.tag.Name
import org.oxycblt.musikr.tag.interpret.Naming
import org.oxycblt.musikr.tag.interpret.Separators
import timber.log.Timber as L

/**
 * Primary manager of music information and loading.
 *
 * Music information is loaded in-memory by this repository using an [IndexingWorker]. Changes in
 * music (loading) can be reacted to with [UpdateListener] and [IndexingListener].
 *
 * @author Alexander Capehart (OxygenCobalt)
 *
 * TODO: Switch listeners to set when you can confirm there are no order-dependent listener
 *   configurations
 */
interface MusicRepository {
    /** The current library */
    val library: Library?

    /** The current state of music loading. Null if no load has occurred yet. */
    val indexingState: IndexingState?

    /**
     * Add an [UpdateListener] to receive updates from this instance.
     *
     * @param listener The [UpdateListener] to add.
     */
    fun addUpdateListener(listener: UpdateListener)

    /**
     * Remove an [UpdateListener] such that it does not receive any further updates from this
     * instance.
     *
     * @param listener The [UpdateListener] to remove.
     */
    fun removeUpdateListener(listener: UpdateListener)

    /**
     * Add an [IndexingListener] to receive updates from this instance.
     *
     * @param listener The [UpdateListener] to add.
     */
    fun addIndexingListener(listener: IndexingListener)

    /**
     * Remove an [IndexingListener] such that it does not receive any further updates from this
     * instance.
     *
     * @param listener The [IndexingListener] to remove.
     */
    fun removeIndexingListener(listener: IndexingListener)

    /**
     * Register an [IndexingWorker] to handle loading operations. Will do nothing if one is already
     * registered.
     *
     * @param worker The [IndexingWorker] to register.
     */
    fun registerWorker(worker: IndexingWorker)

    /**
     * Unregister an [IndexingWorker] and drop any work currently being done by it. Does nothing if
     * given [IndexingWorker] is not the currently registered instance.
     *
     * @param worker The [IndexingWorker] to unregister.
     */
    fun unregisterWorker(worker: IndexingWorker)

    /**
     * Generically search for the [Music] associated with the given [Music.UID]. Note that this
     * method is much slower that type-specific find implementations, so this should only be used if
     * the type of music being searched for is entirely unknown.
     *
     * @param uid The [Music.UID] to search for.
     * @return The expected [Music] information, or null if it could not be found.
     */
    fun find(uid: Music.UID): Music?

    /**
     * Create a new [Playlist] of the given [Song]s.
     *
     * @param name The name of the new [Playlist].
     * @param songs The songs to populate the new [Playlist] with.
     */
    suspend fun createPlaylist(name: String, songs: List<Song>)

    /**
     * Rename a [Playlist].
     *
     * @param playlist The [Playlist] to rename.
     * @param name The name of the new [Playlist].
     */
    suspend fun renamePlaylist(playlist: Playlist, name: String)

    /**
     * Change the moods of [Song]s. The library is rebuilt with the new moods, without reading any
     * files.
     *
     * @param songs The [Song]s to change.
     * @param change The moods to add and remove. Null resets the songs to the moods in their files.
     */
    suspend fun editMoods(songs: List<Song>, change: NameChange?)

    /**
     * Change the genres of [Song]s. The library is rebuilt with the new genres, without reading any
     * files.
     *
     * @param songs The [Song]s to change.
     * @param change The genres to add and remove. Null resets the songs to the genres in their
     *   files.
     */
    suspend fun editGenres(songs: List<Song>, change: NameChange?)

    /**
     * The moods in the file of a [Song], ignoring any edits.
     *
     * @param song The [Song] to read.
     * @return The moods in its file.
     */
    fun fileMoodsOf(song: Song): List<String>

    /**
     * Delete a [Playlist].
     *
     * @param playlist The playlist to delete.
     */
    suspend fun deletePlaylist(playlist: Playlist)

    /**
     * Add the given [Song]s to a [Playlist].
     *
     * @param songs The [Song]s to add to the [Playlist].
     * @param playlist The [Playlist] to add to.
     */
    suspend fun addToPlaylist(songs: List<Song>, playlist: Playlist)

    /**
     * Update the [Song]s of a [Playlist].
     *
     * @param playlist The [Playlist] to update.
     * @param songs The new [Song]s to be contained in the [Playlist].
     */
    suspend fun rewritePlaylist(playlist: Playlist, songs: List<Song>)

    /**
     * Request that a music loading operation is started by the current [IndexingWorker]. Does
     * nothing if one is not available.
     *
     * @param withCache Whether to load with the music cache or not.
     */
    fun requestIndex(withCache: Boolean)

    /**
     * Load the music library. Any prior loads will be canceled.
     *
     * @param worker The [IndexingWorker] to perform the work with.
     * @param withCache Whether to load with the music cache or not.
     * @return The top-level music loading [Job] started.
     */
    suspend fun index(worker: IndexingWorker, withCache: Boolean)

    /** A listener for changes to the stored music information. */
    interface UpdateListener {
        /**
         * Called when a change to the stored music information occurs.
         *
         * @param changes The [Changes] that have occurred.
         */
        fun onMusicChanges(changes: Changes)
    }

    /**
     * Flags indicating which kinds of music information changed.
     *
     * @param deviceLibrary Whether the current songs/albums/artists/genres has changed.
     * @param userLibrary Whether the current playlists have changed.
     */
    data class Changes(val deviceLibrary: Boolean, val userLibrary: Boolean)

    /** A listener for events in the music loading process. */
    interface IndexingListener {
        /** Called when the music loading state changed. */
        fun onIndexingStateChanged()
    }

    /** A persistent worker that can load music in the background. */
    interface IndexingWorker {
        /**
         * Request that the music loading process ([index]) should be started. Any prior loads
         * should be canceled.
         *
         * @param withCache Whether to use the music cache when loading.
         */
        fun requestIndex(withCache: Boolean)
    }
}

/**
 * Represents the current state of the music loader.
 *
 * @author Alexander Capehart (OxygenCobalt)
 */
sealed interface IndexingState {
    /**
     * Music loading is on-going.
     *
     * @param progress The current progress of the music loading.
     */
    data class Indexing(val progress: IndexingProgress) : IndexingState

    /**
     * Music loading has completed.
     *
     * @param error If music loading has failed, the error that occurred will be here. Otherwise, it
     *   will be null.
     */
    data class Completed(val error: Exception?) : IndexingState
}

class MusicRepositoryImpl
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val cache: MutableCache,
    private val storedPlaylists: StoredPlaylists,
    private val settingCovers: SettingCovers,
    private val musicSettings: MusicSettings,
    private val moodRepository: MoodRepository,
    private val genreRepository: GenreRepository,
    private val songMover: SongMover,
    private val tagEditStores: Set<@JvmSuppressWildcards TagEditStore>,
    private val tagFileWriter: Lazy<TagFileWriter>,
) : MusicRepository {
    private val updateListeners = mutableListOf<MusicRepository.UpdateListener>()
    private val indexingListeners = mutableListOf<MusicRepository.IndexingListener>()
    @Volatile private var indexingWorker: IndexingWorker? = null

    @Volatile override var library: MutableLibrary? = null
    @Volatile private var previousCompletedState: IndexingState.Completed? = null
    @Volatile private var currentIndexingState: IndexingState? = null
    override val indexingState: IndexingState?
        get() = currentIndexingState ?: previousCompletedState

    @Synchronized
    override fun addUpdateListener(listener: MusicRepository.UpdateListener) {
        L.d("Adding $listener to update listeners")
        updateListeners.add(listener)
        listener.onMusicChanges(MusicRepository.Changes(deviceLibrary = true, userLibrary = true))
    }

    @Synchronized
    override fun removeUpdateListener(listener: MusicRepository.UpdateListener) {
        L.d("Removing $listener to update listeners")
        if (!updateListeners.remove(listener)) {
            L.w("Update listener $listener was not added prior, cannot remove")
        }
    }

    @Synchronized
    override fun addIndexingListener(listener: MusicRepository.IndexingListener) {
        L.d("Adding $listener to indexing listeners")
        indexingListeners.add(listener)
        listener.onIndexingStateChanged()
    }

    @Synchronized
    override fun removeIndexingListener(listener: MusicRepository.IndexingListener) {
        L.d("Removing $listener from indexing listeners")
        if (!indexingListeners.remove(listener)) {
            L.w("Indexing listener $listener was not added prior, cannot remove")
        }
    }

    @Synchronized
    override fun registerWorker(worker: IndexingWorker) {
        if (indexingWorker != null) {
            L.w("Worker is already registered")
            return
        }
        L.d("Registering worker $worker")
        indexingWorker = worker
    }

    @Synchronized
    override fun unregisterWorker(worker: IndexingWorker) {
        if (indexingWorker !== worker) {
            L.w("Given worker did not match current worker")
            return
        }
        L.d("Unregistering worker $worker")
        indexingWorker = null
        currentIndexingState = null
    }

    @Synchronized
    override fun find(uid: Music.UID) =
        (library?.run {
            findSong(uid)
                ?: findAlbum(uid)
                ?: findArtist(uid)
                ?: findGenre(uid)
                ?: findComposer(uid)
                ?: findMood(uid)
                ?: findPlaylist(uid)
        })

    /**
     * Held while replacing the library, so that a change is never undone by another one that was
     * made to an older library.
     */
    private val libraryMutex = Mutex()

    /** How often playlists were edited. Only use while holding [libraryMutex]. */
    private var playlistEdits = 0

    /**
     * The songs that got another [Music.UID] since the app was started, from [chainSongMoves]. Only
     * use while holding [libraryMutex].
     */
    private var songMoves = mapOf<Music.UID, Music.UID>()

    /**
     * Get songs as they are in this library. The screens may still hold them as they were before
     * the last load, where songs with new tags had another [Music.UID].
     *
     * @param songs The songs to look up.
     * @return The songs in the same order. The ones that are gone are kept as they are.
     */
    private fun Library.currentSongs(songs: List<Song>) = songs.map { song ->
        findSong(song.uid) ?: songMoves[song.uid]?.let(::findSong) ?: song
    }

    /**
     * Change the playlists of the current library.
     *
     * @param edit Make the change and return the new library, or null if there is nothing to
     *   change, such as when the playlist was deleted in the meantime.
     */
    private suspend fun editPlaylists(edit: suspend (MutableLibrary) -> MutableLibrary?) {
        // The caller may go away while this waits, but the edit should not be lost.
        withContext(NonCancellable) {
            libraryMutex.withLock {
                val library = library ?: return@withLock
                playlistEdits++
                val newLibrary = edit(library) ?: return@withLock
                synchronized(this@MusicRepositoryImpl) {
                    this@MusicRepositoryImpl.library = newLibrary
                }
                withContext(Dispatchers.Main) { dispatchLibraryChange(device = false, user = true) }
            }
        }
    }

    override suspend fun createPlaylist(name: String, songs: List<Song>) =
        editPlaylists { library ->
            L.d("Creating playlist $name with ${songs.size} songs")
            library.createPlaylist(name, library.currentSongs(songs))
        }

    override suspend fun renamePlaylist(playlist: Playlist, name: String) =
        editPlaylists { library ->
            val current = library.findPlaylist(playlist.uid) ?: return@editPlaylists null
            L.d("Renaming $current to $name")
            library.renamePlaylist(current, name)
        }

    override suspend fun deletePlaylist(playlist: Playlist) = editPlaylists { library ->
        val current = library.findPlaylist(playlist.uid) ?: return@editPlaylists null
        L.d("Deleting $current")
        library.deletePlaylist(current)
    }

    /** How often moods or genres were edited. Only use while holding [libraryMutex]. */
    private var tagEdits = 0

    /**
     * Change the moods or genres in the current library.
     *
     * @param edit Save the change and return the new library, or null if there is nothing to
     *   change.
     */
    private suspend fun editTags(edit: suspend (MutableLibrary) -> MutableLibrary?) {
        // The caller may go away while this waits, but the edit should not be lost.
        withContext(NonCancellable) {
            libraryMutex.withLock {
                val library = library ?: return@withLock
                tagEdits++
                emitLibrary(edit(library) ?: return@withLock)
            }
        }
    }

    /**
     * Get what the names of songs change to.
     *
     * @param songs The songs to change, which may be older than the current library.
     * @param change The change to make, or null to reset the songs.
     * @param namesOf Gets the names that a song has now.
     * @return The new names of each song that changes, or null for each one that is reset.
     */
    private fun MutableLibrary.applyChange(
        songs: List<Song>,
        change: NameChange?,
        namesOf: (Song) -> List<String>,
    ): Map<Song, List<String>?> {
        val current = currentSongs(songs)
        if (change == null) return current.associateWith { null }
        return current
            .associateWith { change.applyTo(namesOf(it)) }
            .filter { (song, names) -> names != namesOf(song) }
    }

    override suspend fun editMoods(songs: List<Song>, change: NameChange?) = editTags { library ->
        val changes = library.applyChange(songs, change) { song -> song.moods.map { it.name.raw } }
        if (changes.isEmpty()) return@editTags null
        val separators = Separators.from(musicSettings.separators)
        val rows =
            changes.entries.associate { (song, moods) ->
                val extras = library.fileExtrasOf(song)
                // Moods that match the file as it is shown count as the ones in it.
                val file = moodsOf(extras, separators).takeIf { it == moods } ?: moodsIn(extras)
                song.uid to MoodRepository.Change(moods, file, song.format == Format.MPEG3)
            }
        L.d("Editing moods of ${rows.size} songs")
        val overrides = moodRepository.save(rows)
        library.withTagOverrides(overrides, genreRepository.overrides())
    }

    override suspend fun editGenres(songs: List<Song>, change: NameChange?) = editTags { library ->
        val changes =
            library.applyChange(songs, change) { song ->
                song.genres.mapNotNull { (it.name as? Name.Known)?.raw }
            }
        if (changes.isEmpty()) return@editTags null
        val files = library.files()
        val rows =
            changes.entries.associate { (song, genres) ->
                // Genres that match the file as it is shown count as the ones in it.
                val file =
                    library.fileGenresOf(song).takeIf { it == genres }
                        ?: files[song.uid]?.first()?.genres.orEmpty()
                song.uid to GenreRepository.Change(genres, file, song.format == Format.MPEG3)
            }
        L.d("Editing genres of ${rows.size} songs")
        val overrides = genreRepository.save(rows)
        library.withTagOverrides(moodRepository.overrides(), overrides)
    }

    override fun fileMoodsOf(song: Song): List<String> {
        val library = synchronized(this) { library ?: return emptyList() }
        return moodsOf(library.fileExtrasOf(song), Separators.from(musicSettings.separators))
    }

    override suspend fun addToPlaylist(songs: List<Song>, playlist: Playlist) =
        editPlaylists { library ->
            val current = library.findPlaylist(playlist.uid) ?: return@editPlaylists null
            L.d("Adding ${songs.size} songs to $current")
            library.addToPlaylist(current, library.currentSongs(songs))
        }

    override suspend fun rewritePlaylist(playlist: Playlist, songs: List<Song>) =
        editPlaylists { library ->
            val current = library.findPlaylist(playlist.uid) ?: return@editPlaylists null
            L.d("Rewriting $current with ${songs.size} songs")
            library.rewritePlaylist(current, library.currentSongs(songs))
        }

    @Synchronized
    override fun requestIndex(withCache: Boolean) {
        L.d("Requesting index operation [cache=$withCache]")
        indexingWorker?.requestIndex(withCache)
    }

    override suspend fun index(worker: IndexingWorker, withCache: Boolean) {
        L.d("Begin index [cache=$withCache]")
        try {
            indexImpl(withCache)
        } catch (e: CancellationException) {
            // Got cancelled, propagate upwards to top-level co-routine.
            L.d("Loading routine was cancelled")
            throw e
        } catch (e: Exception) {
            // Music loading process failed due to something we have not handled.
            L.e("Music indexing failed")
            L.e(e.stackTraceToString())
            emitIndexingCompletion(e)
        }
    }

    private suspend fun indexImpl(withCache: Boolean) {
        L.d("Index requested, initializing")
        val loadStartMs = System.currentTimeMillis()
        val (oldPlaylistEdits, oldTagEdits) = libraryMutex.withLock { playlistEdits to tagEdits }
        // Obtain configuration information
        val separators = Separators.from(musicSettings.separators)
        L.d("Separators: $separators")
        val nameFactory =
            if (musicSettings.intelligentSorting) {
                Naming.intelligent()
            } else {
                Naming.simple()
            }
        L.d("Names: $nameFactory")
        val currentRevision = musicSettings.revision
        val newRevision = currentRevision?.takeIf { withCache } ?: UUID.randomUUID()
        L.d("Revisions: cur=$currentRevision, new=$newRevision")
        val cache = if (withCache) cache else WriteOnlyMutableCache(cache)
        L.d("Cache: $cache")
        val covers = settingCovers.mutate(context, newRevision)
        L.d("Covers: $covers")
        val fs =
            when (musicSettings.locationMode) {
                LocationMode.SAF -> SAF.from(context, musicSettings.safQuery)
                LocationMode.MEDIA_STORE -> MediaStore.from(context, musicSettings.mediaStoreQuery)
            }
        L.d("FS: $fs")
        val storage = Storage(cache, covers, storedPlaylists)
        val interpretation =
            Interpretation(
                nameFactory,
                separators,
                moodOverrides = moodRepository.overrides(),
                genreOverrides = genreRepository.overrides(),
            )
        val config = Config(fs, storage, interpretation)
        L.d("Running index...")
        val start = System.currentTimeMillis()
        val result = Musikr.new(context, config).run(::emitIndexingProgress)
        L.d("Index finished in ${System.currentTimeMillis() - start}ms")
        // Music loading completed, update the revision right now so we re-use this work
        // later.
        L.d("Revisioning from $currentRevision -> $newRevision")
        musicSettings.revision = newRevision
        // Deliver the library to the rest of the app
        // This will more or less block until all required item translation and
        // cleanup finishes.
        L.d("Emitting new library")
        libraryMutex.withLock {
            // The playlists were read near the start of loading, so they may be outdated by now.
            var library =
                if (playlistEdits != oldPlaylistEdits) {
                    L.d("Playlists were edited while loading, reading them again")
                    result.library.withStoredPlaylists()
                } else {
                    result.library
                }
            // Only now, as the library from the cache does not show what the files hold.
            val moved = orNull { songMover.moveChangedSongs(library) }
            if (moved != null) {
                library = moved.library
                songMoves = chainSongMoves(songMoves, moved.moves)
            }
            val files = library.files()
            val checks = tagEditStores.mapNotNull { orNull { it.checkFiles(files, loadStartMs) } }
            if (tagEdits != oldTagEdits || moved != null || checks.any { it.fileWins }) {
                L.d("Edits of tags changed while loading, applying them again")
                library =
                    library.withTagOverrides(
                        moodRepository.overrides(),
                        genreRepository.overrides(),
                    )
            }
            emitLibrary(library)
            if (checks.any { it.unwritten }) {
                tagFileWriter.get().flush()
            }
        }
        // Clean up old data that is now impossible for the app to be using.
        L.d("Cleanup")
        result.cleanup()
        // Finish up loading.
        L.d("Indexing complete")
        emitIndexingCompletion(null)
    }

    /** Run something that the library can do without, such as when the storage is full. */
    private suspend fun <T> orNull(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            L.e("Unable to update stored song data: ${e.stackTraceToString()}")
            null
        }

    private suspend fun emitIndexingProgress(progress: IndexingProgress) {
        yield()
        synchronized(this) {
            currentIndexingState = IndexingState.Indexing(progress)
            for (listener in indexingListeners) {
                listener.onIndexingStateChanged()
            }
        }
    }

    private suspend fun emitLibrary(newLibrary: MutableLibrary) {
        val deviceLibraryChanged: Boolean
        val userLibraryChanged: Boolean
        // We want to make sure that all reads and writes are synchronized due to the sheer
        // amount of consumers of MusicRepository.
        synchronized(this) {
            // It's possible that this reload might have changed nothing, so make sure that
            // hasn't happened before dispatching a change to all consumers.

            // This is an old compat shim back when device library and user library were different
            // thinks. For the sake of avoiding drastic changes, it sticks around.
            // TODO: Remove this once you start work on kindred.
            deviceLibraryChanged =
                this.library?.songs != newLibrary.songs ||
                    this.library?.albums != newLibrary.albums ||
                    this.library?.artists != newLibrary.artists ||
                    this.library?.genres != newLibrary.genres
            userLibraryChanged = this.library?.playlists != newLibrary.playlists
            if (!deviceLibraryChanged && !userLibraryChanged) {
                L.d("Library has not changed, skipping update")
                return
            }

            this.library = newLibrary
        }

        // Consumers expect their updates to be on the main thread (notably PlaybackService),
        // so switch to it.
        withContext(Dispatchers.Main) {
            dispatchLibraryChange(deviceLibraryChanged, userLibraryChanged)
        }
    }

    private suspend fun emitIndexingCompletion(error: Exception?) {
        yield()
        synchronized(this) {
            previousCompletedState = IndexingState.Completed(error)
            currentIndexingState = null
            L.d("Dispatching completion state [error=$error]")
            for (listener in indexingListeners) {
                listener.onIndexingStateChanged()
            }
        }
    }

    @Synchronized
    private fun dispatchLibraryChange(device: Boolean, user: Boolean) {
        val changes = MusicRepository.Changes(device, user)
        L.d("Dispatching library change [changes=$changes]")
        for (listener in updateListeners) {
            listener.onMusicChanges(changes)
        }
    }
}
