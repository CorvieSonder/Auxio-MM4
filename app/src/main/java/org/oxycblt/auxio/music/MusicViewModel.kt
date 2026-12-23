/*
 * Copyright (c) 2021 Auxio Project
 * MusicViewModel.kt is part of Auxio.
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
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.R
import org.oxycblt.auxio.list.ListSettings
import org.oxycblt.auxio.music.tree.PlaylistTreeRepository
import org.oxycblt.auxio.util.Event
import org.oxycblt.auxio.util.MutableEvent
import org.oxycblt.musikr.Album
import org.oxycblt.musikr.Artist
import org.oxycblt.musikr.Composer
import org.oxycblt.musikr.CustomValue
import org.oxycblt.musikr.Genre
import org.oxycblt.musikr.Grouping
import org.oxycblt.musikr.Mood
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.playlist.ExportConfig
import org.oxycblt.musikr.playlist.ExternalPlaylistManager
import timber.log.Timber as L

/**
 * A [ViewModel] providing data specific to the music loading process.
 *
 * @author Alexander Capehart (OxygenCobalt)
 */
@HiltViewModel
class MusicViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    private val listSettings: ListSettings,
    private val musicRepository: MusicRepository,
    private val playlistTreeRepository: PlaylistTreeRepository,
) : ViewModel(), MusicRepository.UpdateListener, MusicRepository.IndexingListener {
    private val externalPlaylistManager = ExternalPlaylistManager.from(context)

    private val _indexingState = MutableStateFlow<IndexingState?>(null)

    /** The current music loading state, or null if no loading is going on. */
    val indexingState: StateFlow<IndexingState?> = _indexingState

    /** [Statistics] about the last completed music load. */
    val statistics: StateFlow<Statistics?>
        field = MutableStateFlow<Statistics?>(null)

    /**
     * A [PlaylistDecision] command that is awaiting a view capable of responding to it. Null if
     * none currently.
     */
    val playlistDecision: Event<PlaylistDecision>
        field = MutableEvent<PlaylistDecision>()

    val playlistMessage: Event<PlaylistMessage>
        field = MutableEvent<PlaylistMessage>()

    init {
        musicRepository.addUpdateListener(this)
        musicRepository.addIndexingListener(this)
    }

    override fun onCleared() {
        musicRepository.removeUpdateListener(this)
        musicRepository.removeIndexingListener(this)
    }

    override fun onMusicChanges(changes: MusicRepository.Changes) {
        if (!changes.deviceLibrary) return
        val library = musicRepository.library ?: return
        statistics.value =
            Statistics(
                library.songs.size,
                library.albums.size,
                library.artists.size,
                library.genres.size,
                library.songs.sumOf { it.durationMs },
                library.songs.sumOf { it.size },
            )
        L.d("Updated statistics: ${statistics.value}")
    }

    override fun onIndexingStateChanged() {
        _indexingState.value = musicRepository.indexingState
    }

    /** Requests that the music library should be re-loaded while leveraging the cache. */
    fun refresh() {
        L.d("Refreshing library")
        musicRepository.requestIndex(true)
    }

    /** Requests that the music library be re-loaded without the cache. */
    fun rescan() {
        L.d("Rescanning library")
        musicRepository.requestIndex(false)
    }

    /**
     * Create a new generic [Playlist].
     *
     * @param name The name of the new [Playlist]. If null, the user will be prompted for one.
     * @param songs The [Song]s to be contained in the new playlist.
     * @param reason The reason why a new playlist is being created. For all intensive purposes, you
     *   do not need to specify this.
     * @param parent The [Playlist] to create the new playlist in, or null for the top level.
     */
    /**
     * Change the moods of [Song]s.
     *
     * @param changes The new moods of each [Song]. Null resets a song to the moods in its file.
     */
    fun editMoods(changes: Map<Song, List<String>?>) {
        if (changes.isEmpty()) return
        L.d("Editing moods of ${changes.size} songs")
        viewModelScope.launch(Dispatchers.IO) { musicRepository.editMoods(changes) }
    }

    fun createPlaylist(
        name: String? = null,
        songs: List<Song> = listOf(),
        reason: PlaylistDecision.New.Reason = PlaylistDecision.New.Reason.NEW,
        parent: Playlist? = null,
    ) {
        if (name != null) {
            L.d("Creating $name with ${songs.size} songs]")
            viewModelScope.launch(Dispatchers.IO) {
                val existing =
                    musicRepository.library?.playlists?.mapTo(mutableSetOf()) { it.uid }.orEmpty()
                musicRepository.createPlaylist(name, songs)
                if (parent != null) {
                    // The new playlist is not returned, so find it as the one that did not exist.
                    val created = musicRepository.library?.playlists?.find { it.uid !in existing }
                    if (created != null) {
                        withContext(Dispatchers.Main) {
                            playlistTreeRepository.move(listOf(created), parent)
                        }
                    }
                }
                val message =
                    when (reason) {
                        PlaylistDecision.New.Reason.NEW,
                        PlaylistDecision.New.Reason.SAVE_QUEUE -> PlaylistMessage.NewPlaylistSuccess
                        PlaylistDecision.New.Reason.ADD -> PlaylistMessage.AddSuccess
                        PlaylistDecision.New.Reason.IMPORT -> PlaylistMessage.ImportSuccess
                    }
                playlistMessage.put(message)
            }
        } else {
            L.d("Launching creation dialog for ${songs.size} songs")
            playlistDecision.put(PlaylistDecision.New(songs, null, reason, parent))
        }
    }

    /**
     * Import a playlist from a file [Uri]. Errors pushed to [playlistMessage].
     *
     * @param uri The [Uri] of the file to import. If null, the user will be prompted with a file
     *   picker.
     * @param target The [Playlist] to import to. If null, a new playlist will be created. Note the
     *   [Playlist] will not be renamed to the name of the imported playlist.
     * @see ExternalPlaylistManager
     */
    fun importPlaylist(uri: Uri? = null, target: Playlist? = null) {
        if (uri != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val importedPlaylist = externalPlaylistManager.import(uri)
                if (importedPlaylist == null) {
                    L.e("Could not import playlist")
                    playlistMessage.put(PlaylistMessage.ImportFailed)
                    return@launch
                }

                val library = musicRepository.library ?: return@launch
                val songs =
                    importedPlaylist.paths.mapNotNull {
                        it.firstNotNullOfOrNull(library::findSongByPath)
                    }

                if (songs.isEmpty()) {
                    L.e("No songs found")
                    playlistMessage.put(PlaylistMessage.ImportFailed)
                    return@launch
                }

                if (target !== null) {
                    if (importedPlaylist.name != null && importedPlaylist.name != target.name.raw) {
                        playlistDecision.put(
                            PlaylistDecision.Rename(
                                target,
                                importedPlaylist.name,
                                songs,
                                PlaylistDecision.Rename.Reason.IMPORT,
                            ),
                        )
                    } else {
                        musicRepository.rewritePlaylist(target, songs)
                        playlistMessage.put(PlaylistMessage.ImportSuccess)
                    }
                } else {
                    playlistDecision.put(
                        PlaylistDecision.New(
                            songs,
                            importedPlaylist.name,
                            PlaylistDecision.New.Reason.IMPORT,
                        ),
                    )
                }
            }
        } else {
            L.d("Launching import picker")
            playlistDecision.put(PlaylistDecision.Import(target))
        }
    }

    /**
     * Export a [Playlist] to a file [Uri]. Errors pushed to [playlistMessage].
     *
     * @param playlist The [Playlist] to export.
     * @param uri The [Uri] to export to. If null, the user will be prompted for one.
     */
    fun exportPlaylist(playlist: Playlist, uri: Uri? = null, config: ExportConfig? = null) {
        if (uri != null && config != null) {
            L.d("Exporting playlist to $uri")
            viewModelScope.launch(Dispatchers.IO) {
                if (externalPlaylistManager.export(playlist, uri, config)) {
                    playlistMessage.put(PlaylistMessage.ExportSuccess)
                } else {
                    playlistMessage.put(PlaylistMessage.ExportFailed)
                }
            }
        } else {
            L.d("Launching export dialog")
            playlistDecision.put(PlaylistDecision.Export(playlist))
        }
    }

    /**
     * Rename the given playlist.
     *
     * @param playlist The [Playlist] to rename,
     * @param name The new name of the [Playlist]. If null, the user will be prompted for a name.
     * @param applySongs The songs to apply to the playlist after renaming. If empty, no songs will
     *   be applied. This argument is internal and does not need to be specified in normal use.
     * @param reason The reason why the playlist is being renamed. This argument is internal and
     *   does not need to be specified in normal use.
     */
    fun renamePlaylist(
        playlist: Playlist,
        name: String? = null,
        applySongs: List<Song> = listOf(),
        reason: PlaylistDecision.Rename.Reason = PlaylistDecision.Rename.Reason.ACTION,
    ) {
        if (name != null) {
            L.d("Renaming $playlist to $name")
            viewModelScope.launch(Dispatchers.IO) {
                musicRepository.renamePlaylist(playlist, name)
                if (applySongs.isNotEmpty()) {
                    musicRepository.rewritePlaylist(playlist, applySongs)
                }
                val message =
                    when (reason) {
                        PlaylistDecision.Rename.Reason.ACTION -> PlaylistMessage.RenameSuccess
                        PlaylistDecision.Rename.Reason.IMPORT -> PlaylistMessage.ImportSuccess
                    }
                playlistMessage.put(message)
            }
        } else {
            L.d("Launching rename dialog for $playlist")
            playlistDecision.put(PlaylistDecision.Rename(playlist, null, applySongs, reason))
        }
    }

    /**
     * Replace the songs of a [Playlist].
     *
     * @param playlist The [Playlist] to change.
     * @param songs The [Song]s the playlist should hold from now on.
     */
    fun rewritePlaylist(playlist: Playlist, songs: List<Song>) {
        L.d("Rewriting $playlist to ${songs.size} songs")
        viewModelScope.launch(Dispatchers.IO) { musicRepository.rewritePlaylist(playlist, songs) }
    }

    /**
     * Remove songs from several playlists, one after another so that no edit is lost.
     *
     * @param playlists The [Playlist]s to remove the songs from.
     * @param songs The [Song]s to remove.
     */
    fun removeFromPlaylists(playlists: List<Playlist>, songs: Set<Song>) {
        L.d("Removing ${songs.size} songs from ${playlists.size} playlists")
        viewModelScope.launch(Dispatchers.IO) {
            for (uid in playlists.map { it.uid }) {
                val playlist = musicRepository.library?.findPlaylist(uid) ?: continue
                musicRepository.rewritePlaylist(playlist, playlist.songs.filter { it !in songs })
            }
        }
    }

    /**
     * Delete a [Playlist].
     *
     * @param playlist The playlist to delete.
     * @param rude Whether to immediately delete the playlist or prompt the user first. This should
     *   be false at almost all times. This argument is internal and does not need to be specified
     *   in normal use.
     * @param withChildren Whether to also delete every playlist nested inside [playlist]. If false,
     *   the playlists directly inside it move up a level.
     */
    fun deletePlaylist(playlist: Playlist, rude: Boolean = false, withChildren: Boolean = false) =
        deletePlaylists(listOf(playlist), rude, withChildren)

    /**
     * Delete several [Playlist]s.
     *
     * @param playlists The playlists to delete.
     * @param rude Whether to immediately delete the playlists or prompt the user first.
     * @param withChildren Whether to also delete every playlist nested inside [playlists]. If
     *   false, the playlists inside them move up to the nearest level that is not deleted.
     */
    fun deletePlaylists(
        playlists: List<Playlist>,
        rude: Boolean = false,
        withChildren: Boolean = false,
    ) {
        if (playlists.isEmpty()) return
        if (rude) {
            L.d("Deleting ${playlists.size} playlists")
            viewModelScope.launch(Dispatchers.IO) {
                // Children that move up and clash with a name in their new level are renamed.
                val renames = mutableListOf<Pair<Playlist, String>>()
                val deleted =
                    withContext(Dispatchers.Main) {
                        val tree = playlistTreeRepository
                        if (withChildren) {
                            (playlists + playlists.flatMap(tree::descendantsOf)).distinctBy {
                                it.uid
                            }
                        } else {
                            val deletedUids = playlists.mapTo(mutableSetOf()) { it.uid }
                            // Level (parent UID, null for the top level) -> names used in it.
                            val takenNames = mutableMapOf<Music.UID?, MutableSet<String>>()
                            for (playlist in playlists) {
                                val target =
                                    tree.pathOf(playlist).lastOrNull {
                                        it.uid !in deletedUids
                                    }
                                val children =
                                    tree.childrenOf(playlist).filter { it.uid !in deletedUids }
                                val taken =
                                    takenNames.getOrPut(target?.uid) {
                                        tree
                                            .childrenOf(target)
                                            .filter { it.uid !in deletedUids }
                                            .mapTo(mutableSetOf()) { it.name.raw }
                                    }
                                for (child in children) {
                                    val name = uniqueName(child.name.raw, taken)
                                    taken.add(name)
                                    if (name != child.name.raw) {
                                        renames.add(child to name)
                                    }
                                }
                                tree.move(children, target)
                            }
                            playlists
                        }
                    }
                for ((child, name) in renames) {
                    L.d("Renaming $child to $name to keep names unique in its level")
                    musicRepository.renamePlaylist(child, name)
                }
                for (it in deleted) {
                    musicRepository.deletePlaylist(it)
                }
                withContext(Dispatchers.Main) { playlistTreeRepository.forget(deleted) }
                playlistMessage.put(PlaylistMessage.DeleteSuccess)
            }
        } else {
            L.d("Launching deletion dialog for ${playlists.size} playlists")
            playlistDecision.put(PlaylistDecision.Delete(playlists))
        }
    }

    /**
     * Make a playlist name unique in a level by adding " (2)", " (3)" and so on to it.
     *
     * @param name The wanted name.
     * @param taken The names already used in the level.
     * @return [name] if it is free, otherwise the first free numbered variant of it.
     */
    private fun uniqueName(name: String, taken: Set<String>): String {
        if (name !in taken) {
            return name
        }
        var i = 2
        while ("$name ($i)" in taken) {
            ++i
        }
        return "$name ($i)"
    }

    /**
     * Add a [Song] to a [Playlist].
     *
     * @param song The [Song] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(song: Song, playlist: Playlist? = null) {
        L.d("Adding $song to playlist")
        addToPlaylist(listOf(song), playlist)
    }

    /**
     * Add an [Album] to a [Playlist].
     *
     * @param album The [Album] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(album: Album, playlist: Playlist? = null) {
        L.d("Adding $album to playlist")
        addToPlaylist(listSettings.albumSongSort.songs(album.songs), playlist)
    }

    /**
     * Add an [Artist] to a [Playlist].
     *
     * @param artist The [Artist] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(artist: Artist, playlist: Playlist? = null) {
        L.d("Adding $artist to playlist")
        addToPlaylist(listSettings.artistSongSort.songs(artist.songs), playlist)
    }

    /**
     * Add a [Composer] to a [Playlist].
     *
     * @param composer The [Composer] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(composer: Composer, playlist: Playlist? = null) {
        L.d("Adding $composer to playlist")
        addToPlaylist(listSettings.composerSongSort.songs(composer.songs), playlist)
    }

    /**
     * Add a [Mood] to a [Playlist].
     *
     * @param mood The [Mood] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(mood: Mood, playlist: Playlist? = null) {
        L.d("Adding $mood to playlist")
        addToPlaylist(listSettings.moodSongSort.songs(mood.songs), playlist)
    }

    /**
     * Add a [Grouping] to a [Playlist].
     *
     * @param grouping The [Grouping] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(grouping: Grouping, playlist: Playlist? = null) {
        L.d("Adding $grouping to playlist")
        addToPlaylist(listSettings.groupingSongSort.songs(grouping.songs), playlist)
    }

    /**
     * Add a [CustomValue] to a [Playlist].
     *
     * @param custom value The [CustomValue] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(customValue: CustomValue, playlist: Playlist? = null) {
        L.d("Adding $customValue to playlist")
        addToPlaylist(listSettings.customValueSongSort.songs(customValue.songs), playlist)
    }

    /**
     * Add a [Genre] to a [Playlist].
     *
     * @param genre The [Genre] to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(genre: Genre, playlist: Playlist? = null) {
        L.d("Adding $genre to playlist")
        addToPlaylist(listSettings.genreSongSort.songs(genre.songs), playlist)
    }

    /**
     * Add [Song]s to a [Playlist].
     *
     * @param songs The [Song]s to add to the [Playlist].
     * @param playlist The [Playlist] to add to. If null, the user will be prompted for one.
     */
    fun addToPlaylist(songs: List<Song>, playlist: Playlist? = null) {
        if (playlist != null) {
            L.d("Adding ${songs.size} songs to $playlist")
            viewModelScope.launch(Dispatchers.IO) {
                musicRepository.addToPlaylist(songs, playlist)
                playlistMessage.put(PlaylistMessage.AddSuccess)
            }
        } else {
            L.d("Launching addition dialog for songs=${songs.size}")
            playlistDecision.put(PlaylistDecision.Add(songs))
        }
    }

    /**
     * Non-manipulated statistics bound the last successful music load.
     *
     * @param songs The amount of [Song]s that were loaded.
     * @param albums The amount of [Album]s that were created.
     * @param artists The amount of [Artist]s that were created.
     * @param genres The amount of [Genre]s that were created.
     * @param durationMs The total duration of all songs in the library, in milliseconds.
     */
    data class Statistics(
        val songs: Int,
        val albums: Int,
        val artists: Int,
        val genres: Int,
        val durationMs: Long,
        val totalSizeBytes: Long,
    )
}

/**
 * Navigation command for when a [Playlist] must have some operation performed on it by the user.
 *
 * @author Alexander Capehart (OxygenCobalt)
 */
sealed interface PlaylistDecision {
    /**
     * Navigate to a dialog that allows a user to pick a name for a new [Playlist].
     *
     * @param songs The [Song]s to contain in the new [Playlist].
     * @param template An existing playlist name that should be editable in the opened dialog. If
     *   null, a placeholder should be created and shown as a hint instead.
     * @param reason The reason why a new playlist is being created. For all intensive purposes, you
     *   do not need to specify this.
     * @param parent The [Playlist] to create the new playlist in, or null for the top level.
     */
    data class New(
        val songs: List<Song>,
        val template: String?,
        val reason: Reason,
        val parent: Playlist? = null,
    ) : PlaylistDecision {
        enum class Reason {
            NEW,
            ADD,
            IMPORT,
            /** The dialog takes the songs from the current queue, so none have to be given. */
            SAVE_QUEUE,
        }
    }

    /**
     * Navigate to a file picker to import a playlist from.
     *
     * @param target The [Playlist] to import to. If null, then the file imported will create a new
     *   playlist.
     */
    data class Import(val target: Playlist?) : PlaylistDecision

    /**
     * Navigate to a dialog that allows a user to rename an existing [Playlist].
     *
     * @param playlist The playlist to act on.
     */
    data class Rename(
        val playlist: Playlist,
        val template: String?,
        val applySongs: List<Song>,
        val reason: Reason,
    ) : PlaylistDecision {
        enum class Reason {
            ACTION,
            IMPORT,
        }
    }

    /**
     * Navigate to a dialog that allows the user to export a [Playlist].
     *
     * @param playlist The [Playlist] to export.
     */
    data class Export(val playlist: Playlist) : PlaylistDecision

    /**
     * Navigate to a dialog that confirms the deletion of an existing [Playlist].
     *
     * @param playlist The playlist to act on.
     */
    data class Delete(val playlists: List<Playlist>) : PlaylistDecision

    /**
     * Navigate to a dialog that allows the user to add [Song]s to a [Playlist].
     *
     * @param songs The [Song]s to add to the chosen [Playlist].
     */
    data class Add(val songs: List<Song>) : PlaylistDecision
}

sealed interface PlaylistMessage {
    val stringRes: Int

    data object NewPlaylistSuccess : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.lng_playlist_created
    }

    data object ImportSuccess : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.lng_playlist_imported
    }

    data object ImportFailed : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.err_import_failed
    }

    data object RenameSuccess : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.lng_playlist_renamed
    }

    data object DeleteSuccess : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.lng_playlist_deleted
    }

    data object AddSuccess : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.lng_playlist_added
    }

    data object ExportSuccess : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.lng_playlist_exported
    }

    data object ExportFailed : PlaylistMessage {
        override val stringRes: Int
            get() = R.string.err_export_failed
    }
}
