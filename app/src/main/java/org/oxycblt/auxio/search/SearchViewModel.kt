/*
 * Copyright (c) 2021 Auxio Project
 * SearchViewModel.kt is part of Auxio.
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
 
package org.oxycblt.auxio.search

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import org.oxycblt.auxio.R
import org.oxycblt.auxio.list.BasicHeader
import org.oxycblt.auxio.list.Item
import org.oxycblt.auxio.list.PlainDivider
import org.oxycblt.auxio.list.sort.Sort
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.music.MusicType
import org.oxycblt.auxio.music.rating.Rating
import org.oxycblt.auxio.music.rating.RatingRepository
import org.oxycblt.auxio.music.tags.CustomTag
import org.oxycblt.auxio.playback.PlaySong
import org.oxycblt.auxio.playback.PlaybackSettings
import org.oxycblt.musikr.Library
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Song
import timber.log.Timber as L

/**
 * An [ViewModel] that keeps performs search operations and tracks their results.
 *
 * @author Alexander Capehart (OxygenCobalt)
 */
@HiltViewModel
class SearchViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val searchEngine: SearchEngine,
    private val searchSettings: SearchSettings,
    private val playbackSettings: PlaybackSettings,
    private val ratingRepository: RatingRepository,
) : ViewModel(), MusicRepository.UpdateListener, RatingRepository.Listener {
    private var lastQuery: String? = null
    private var currentSearchJob: Job? = null

    /** The results of the last [search] call, if any. */
    val searchResults: StateFlow<List<Item>>
        field = MutableStateFlow(listOf<Item>())

    /** The genres or moods picked to search for. */
    val tagFilter: StateFlow<TagFilter>
        field = MutableStateFlow(TagFilter())

    /** The [PlaySong] instructions to use when playing a [Song]. */
    val playWith
        get() = playbackSettings.playInListWith

    init {
        musicRepository.addUpdateListener(this)
        ratingRepository.addListener(this)
    }

    override fun onCleared() {
        musicRepository.removeUpdateListener(this)
        ratingRepository.removeListener(this)
    }

    override fun onRatingsChanged() {
        if (ratingRepository.searchMinRating != null) {
            L.d("Ratings changed, re-searching library")
            search(lastQuery)
        }
    }

    override fun onMusicChanges(changes: MusicRepository.Changes) {
        if (changes.deviceLibrary || changes.userLibrary) {
            L.d("Music changed, re-searching library")
            dropMissingTags()
            search(lastQuery)
        }
    }

    /** Unpick tags that are no longer in the library, as they would match nothing. */
    private fun dropMissingTags() {
        val library = musicRepository.library ?: return
        val current = tagFilter.value
        if (!current.isActive) return
        val existing = current.type.allIn(library).mapTo(mutableSetOf()) { it.uid }
        tagFilter.value = current.copy(picked = current.picked intersect existing)
    }

    /**
     * Asynchronously search the music library. Results will be pushed to [searchResults]. Will
     * cancel any previous search operations started prior.
     *
     * @param query The query to search the music library for.
     */
    fun search(query: String?) {
        // Cancel the previous background search.
        currentSearchJob?.cancel()
        lastQuery = query

        val library = musicRepository.library
        val tags = tagFilter.value
        if (library == null || (query.isNullOrEmpty() && !tags.isActive)) {
            L.d("Cannot search for the current query, aborting")
            searchResults.value = listOf()
            return
        }

        // Searching is time-consuming, so do it in the background.
        L.d("Searching music library for $query")
        currentSearchJob =
            viewModelScope.launch(Dispatchers.Default) {
                searchResults.value =
                    if (tags.isActive) {
                            searchTagsImpl(library, query.orEmpty(), tags)
                        } else {
                            searchImpl(library, query.orEmpty())
                        }
                        .also { yield() }
            }
    }

    private suspend fun searchImpl(library: Library, query: String): List<Item> {
        val filters = searchSettings.filters

        val items =
            if (!filters.isEmpty()) {
                SearchEngine.Items(
                    songs = if (MusicType.SONGS in filters) library.songs else null,
                    albums = if (MusicType.ALBUMS in filters) library.albums else null,
                    artists = if (MusicType.ARTISTS in filters) library.artists else null,
                    genres = if (MusicType.GENRES in filters) library.genres else null,
                    playlists = if (MusicType.PLAYLISTS in filters) library.playlists else null,
                    composers = if (MusicType.COMPOSERS in filters) library.composers else null,
                    moods = if (MusicType.MOODS in filters) library.moods else null,
                    groupings = if (MusicType.GROUPINGS in filters) library.groupings else null,
                    customValues =
                        library.customValues
                            .filter { MusicType.customOf(it.slot) in filters }
                            .ifEmpty { null },
                )
            } else {
                SearchEngine.Items(
                    songs = library.songs,
                    albums = library.albums,
                    artists = library.artists,
                    genres = library.genres,
                    playlists = library.playlists,
                    composers = library.composers,
                    moods = library.moods,
                    groupings = library.groupings,
                    customValues = library.customValues,
                )
            }

        return createList(searchEngine.search(items, query))
    }

    /**
     * Search only the songs that match the picked tags, and their artists. Text also finds songs by
     * the name of their artists.
     */
    private suspend fun searchTagsImpl(
        library: Library,
        query: String,
        tags: TagFilter,
    ): List<Item> {
        val filters = searchSettings.filters
        val showArtists = MusicType.ARTISTS in filters
        val showSongs = MusicType.SONGS in filters || !showArtists
        val songs = tags.songsIn(library)
        val artists = songs.flatMapTo(mutableSetOf()) { it.artists }

        if (query.isEmpty()) {
            // Every artist would only push the songs down, so they have to be asked for.
            return createList(
                SearchEngine.Items(
                    songs = songs.takeIf { showSongs && it.isNotEmpty() },
                    artists = artists.takeIf { showArtists && it.isNotEmpty() },
                ),
            )
        }

        val found = searchEngine.search(SearchEngine.Items(songs = songs, artists = artists), query)
        val foundSongs = found.songs.orEmpty().toSet()
        val foundArtists = found.artists.orEmpty().toSet()
        val allSongs = songs.filter { it in foundSongs || it.artists.any(foundArtists::contains) }
        return createList(
            SearchEngine.Items(
                songs = allSongs.takeIf { showSongs && it.isNotEmpty() },
                artists = found.artists.takeIf { showArtists || MusicType.SONGS !in filters },
            ),
        )
    }

    private fun createList(results: SearchEngine.Items): List<Item> {
        return buildList {
            results.artists?.let {
                L.d("Adding ${it.size} artists to search results")
                val header = BasicHeader(R.string.lbl_artists)
                add(header)
                addAll(SORT.artists(it))
            }
            results.albums?.let {
                L.d("Adding ${it.size} albums to search results")
                val header = BasicHeader(R.string.lbl_albums)
                if (isNotEmpty()) {
                    add(PlainDivider(header))
                }

                add(header)
                addAll(SORT.albums(it))
            }
            results.playlists?.let {
                L.d("Adding ${it.size} playlists to search results")
                val header = BasicHeader(R.string.lbl_playlists)
                if (isNotEmpty()) {
                    add(PlainDivider(header))
                }

                add(header)
                addAll(SORT.playlists(it))
            }
            results.genres?.let {
                L.d("Adding ${it.size} genres to search results")
                val header = BasicHeader(R.string.lbl_genres)
                if (isNotEmpty()) {
                    add(PlainDivider(header))
                }

                add(header)
                addAll(SORT.genres(it))
            }
            results.composers?.let {
                L.d("Adding ${it.size} composers to search results")
                val header = BasicHeader(R.string.lbl_composers)
                if (isNotEmpty()) {
                    add(PlainDivider(header))
                }

                add(header)
                addAll(SORT.composers(it))
            }
            results.moods?.let {
                L.d("Adding ${it.size} moods to search results")
                val header = BasicHeader(R.string.lbl_moods)
                if (isNotEmpty()) {
                    add(PlainDivider(header))
                }

                add(header)
                addAll(SORT.moods(it))
            }
            results.groupings?.let {
                L.d("Adding ${it.size} groupings to search results")
                val header = BasicHeader(R.string.lbl_groupings)
                if (isNotEmpty()) {
                    add(PlainDivider(header))
                }

                add(header)
                addAll(SORT.groupings(it))
            }
            results.customValues?.let { customValues ->
                // One section per custom tag, in slot order, titled with the tag's name.
                for ((slot, values) in customValues.groupBy { it.slot }.toSortedMap()) {
                    L.d("Adding ${values.size} values of custom tag $slot to search results")
                    val header =
                        BasicHeader(R.string.lbl_custom_value, CustomTag.nameOf(context, slot))
                    if (isNotEmpty()) {
                        add(PlainDivider(header))
                    }

                    add(header)
                    addAll(SORT.customValues(values))
                }
            }
            val minRating = ratingRepository.searchMinRating
            results.songs
                ?.let { ratingRepository.filterSongs(it, minRating) }
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    L.d("Adding ${it.size} songs to search results")
                    val header = BasicHeader(R.string.lbl_songs)
                    if (isNotEmpty()) {
                        add(PlainDivider(header))
                    }

                    add(header)
                    addAll(SORT.songs(it))
                }
        }
    }

    /** The current filters used for search. */
    val filters: Set<MusicType>
        get() = searchSettings.filters

    /**
     * Update the filters used by search. Will trigger a research.
     *
     * @param filters The new filters to use.
     */
    fun updateFilters(filters: Set<MusicType>) {
        searchSettings.filters = filters
        search(lastQuery)
    }

    /** The lowest [Rating] of songs shown in the results, or null to show all songs. */
    val minRating: Rating?
        get() = ratingRepository.searchMinRating

    /**
     * Update the lowest [Rating] of songs shown in the results. Will trigger a research.
     *
     * @param minRating The new lowest [Rating], or null to show all songs.
     */
    fun updateMinRating(minRating: Rating?) {
        // Re-searching happens through the rating listener.
        ratingRepository.searchMinRating = minRating
        search(lastQuery)
    }

    /** Get all tags of a type in the library, sorted by name. */
    fun tagsOf(type: TagType): List<MusicParent> {
        val library = musicRepository.library ?: return emptyList()
        return when (type) {
            TagType.GENRES -> SORT.genres(library.genres)
            TagType.MOODS -> SORT.moods(library.moods)
        }
    }

    /**
     * Update the tags to search for. Replaces picked tags of another type. Will trigger a research.
     *
     * @param type The type of the tags.
     * @param picked The [Music.UID]s of the tags, empty to search without tags.
     */
    fun pickTags(type: TagType, picked: Set<Music.UID>) {
        tagFilter.value = tagFilter.value.copy(type = type, picked = picked.toSet())
        search(lastQuery)
    }

    /** Switch between songs with all picked tags and songs with any of them. */
    fun toggleTagMatchMode() {
        val current = tagFilter.value
        tagFilter.value =
            current.copy(
                mode =
                    when (current.mode) {
                        TagMatchMode.ALL -> TagMatchMode.ANY
                        TagMatchMode.ANY -> TagMatchMode.ALL
                    },
            )
        search(lastQuery)
    }

    /** The songs to queue when a song in the results is tapped, null to use [playWith]. */
    val songsToQueue: List<Song>?
        get() =
            if (tagFilter.value.isActive && searchSettings.playTagResults) {
                searchResults.value.filterIsInstance<Song>()
            } else {
                null
            }

    private companion object {
        val SORT = Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
    }
}
