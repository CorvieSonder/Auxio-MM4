/*
 * Copyright (c) 2024 Auxio Project
 * Library.kt is part of Auxio.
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
 
package org.oxycblt.musikr

import org.oxycblt.musikr.fs.Path

/**
 * An immutable music library.
 *
 * No operations here will create side effects.
 */
interface Library {
    val songs: Collection<Song>
    val albums: Collection<Album>
    val artists: Collection<Artist>
    val genres: Collection<Genre>
    val composers: Collection<Composer>
    val moods: Collection<Mood>
    val playlists: Collection<Playlist>

    /**
     * Whether this library is empty (i.e no songs, which means no other music item)
     *
     * @return true if this library is empty, false otherwise
     */
    fun empty(): Boolean

    /**
     * Find a [Song] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the song
     * @return the song if found, null otherwise
     */
    fun findSong(uid: Music.UID): Song?

    /**
     * Find a [Song] by it's [Path]
     *
     * @param path the [Path] of the song
     * @return the song if found, null otherwise
     */
    fun findSongByPath(path: Path): Song?

    /**
     * Find an [Album] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the album
     * @return the album if found, null otherwise
     */
    fun findAlbum(uid: Music.UID): Album?

    /**
     * Find an [Artist] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the artist
     * @return the artist if found, null otherwise
     */
    fun findArtist(uid: Music.UID): Artist?

    /**
     * Find a [Genre] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the genre
     * @return the genre if found, null otherwise
     */
    fun findGenre(uid: Music.UID): Genre?

    /**
     * Find a [Composer] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the composer
     * @return the composer if found, null otherwise
     */
    fun findComposer(uid: Music.UID): Composer?

    /**
     * Find a [Mood] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the mood
     * @return the mood if found, null otherwise
     */
    fun findMood(uid: Music.UID): Mood?

    /**
     * Find a [Playlist] by it's [Music.UID]
     *
     * @param uid the [Music.UID] of the playlist
     * @return the playlist if found, null otherwise
     */
    fun findPlaylist(uid: Music.UID): Playlist?

    /**
     * Find a [Playlist] by it's name
     *
     * @param name the name of the playlist
     * @return the playlist if found, null otherwise
     */
    fun findPlaylistByName(name: String): Playlist?
}

/**
 * An audio file as it was read, before any overrides.
 *
 * @param uid the [Music.UID] of the song in this file
 * @param path the location of the file
 * @param modifiedMs when the file was last changed
 * @param durationMs the length of the song
 * @param extras the additional tags, see [Song.extras]
 * @param genres the genres before they were split with the separators of the user
 */
data class SongFile(
    val uid: Music.UID,
    val path: Path,
    val modifiedMs: Long,
    val durationMs: Long,
    val extras: Map<String, List<String>>,
    val genres: List<String>,
)

/**
 * A mutable extension of [Library].
 *
 * Operations here will cause side-effects within the [Config] used when this library was loaded.
 * However, it won't actually mutate the [Library] itself, rather return a cloned instance with the
 * changes applied. It is up to the client to update their reference to the library within their
 * state handling.
 */
interface MutableLibrary : Library {
    /**
     * Every file that was read, before any overrides.
     *
     * @return the files of each song, by song [Music.UID]. Usually one, or several if there are
     *   copies with the same tags. The one that is shown as the [Song] comes first.
     */
    fun files(): Map<Music.UID, List<SongFile>>

    /**
     * The tags of a [Song] exactly as they were read from its file, before any mood overrides.
     *
     * @param song the song to get the tags of
     * @return the tags as read from the file
     */
    fun fileExtrasOf(song: Song): Map<String, List<String>>

    /**
     * The genres of a [Song] exactly as they were read from its file, before any genre overrides.
     *
     * @param song the song to get the genres of
     * @return the genres as read from the file, or an empty list if it has none
     */
    fun fileGenresOf(song: Song): List<String>

    /**
     * Rebuild this library with the given moods and genres in place of the tagged ones. No files
     * are read. Overrides from an earlier call are dropped, so always give all of them.
     *
     * @param moods the moods of each overridden song, by song [Music.UID]. An empty list removes
     *   all moods from that song. Songs not in the map keep their tagged moods.
     * @param genres the genres of each overridden song, in the same form as [moods].
     * @return a new [MutableLibrary] with the overrides applied
     */
    suspend fun withTagOverrides(
        moods: Map<Music.UID, List<String>>,
        genres: Map<Music.UID, List<String>>,
    ): MutableLibrary

    /**
     * Read the stored playlists again. Use this if playlists were edited through another
     * [MutableLibrary] while this one was loading.
     *
     * @return a new [MutableLibrary] with the playlists as they are stored now
     */
    suspend fun withStoredPlaylists(): MutableLibrary

    /**
     * Point the stored playlists to the new [Music.UID]s of songs whose tags have changed.
     *
     * @param moves the new [Music.UID] of each song, by its old one
     * @return a new [MutableLibrary] with the playlists as they are stored now
     */
    suspend fun withMovedSongs(moves: Map<Music.UID, Music.UID>): MutableLibrary

    /**
     * Create a new [Playlist] with the given name and songs.
     *
     * This will commit the new playlist to the stored playlists in the [Config] used to load the
     * library.
     *
     * @param name the name of the playlist
     * @param songs the songs to add to the playlist
     * @return a new [MutableLibrary] with the new playlist
     */
    suspend fun createPlaylist(name: String, songs: List<Song>): MutableLibrary

    /**
     * Rename a [Playlist].
     *
     * This will commit to whatever playlist source the given [Playlist] was loaded from.
     *
     * @param playlist the playlist to rename
     * @param name the new name of the playlist
     * @return a new [MutableLibrary] with the renamed playlist
     */
    suspend fun renamePlaylist(playlist: Playlist, name: String): MutableLibrary

    /**
     * Add songs to a [Playlist].
     *
     * This will commit to whatever playlist source the given [Playlist] was loaded from.
     *
     * @param playlist the playlist to add songs to
     * @param songs the songs to add to the playlist
     * @return a new [MutableLibrary] with the edited playlist
     */
    suspend fun addToPlaylist(playlist: Playlist, songs: List<Song>): MutableLibrary

    /**
     * Replace the songs of a [Playlist].
     *
     * This will commit to whatever playlist source the given [Playlist] was loaded from. Stored
     * entries whose songs are not in this library are kept, so that they return with their songs.
     *
     * @param playlist the playlist to change
     * @param songs the songs that the playlist should hold
     * @return a new [MutableLibrary] with the edited playlist
     */
    suspend fun rewritePlaylist(playlist: Playlist, songs: List<Song>): MutableLibrary

    /**
     * Remove a [Playlist].
     *
     * This will commit to whatever playlist source the given [Playlist] was loaded from.
     *
     * @param playlist the playlist to delete
     * @return a new [MutableLibrary] with the edited playlist
     */
    suspend fun deletePlaylist(playlist: Playlist): MutableLibrary
}
