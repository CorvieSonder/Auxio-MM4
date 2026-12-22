/*
 * Copyright (c) 2021 Auxio Project
 * SearchFragment.kt is part of Auxio.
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

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.children
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.postDelayed
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.transition.MaterialSharedAxis
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.FragmentSearchBinding
import org.oxycblt.auxio.detail.DetailViewModel
import org.oxycblt.auxio.detail.Show
import org.oxycblt.auxio.list.Item
import org.oxycblt.auxio.list.ListFragment
import org.oxycblt.auxio.list.ListViewModel
import org.oxycblt.auxio.list.PlainDivider
import org.oxycblt.auxio.list.PlainHeader
import org.oxycblt.auxio.list.menu.Menu
import org.oxycblt.auxio.music.MusicSettings
import org.oxycblt.auxio.music.MusicType
import org.oxycblt.auxio.music.MusicViewModel
import org.oxycblt.auxio.music.PlaylistDecision
import org.oxycblt.auxio.music.PlaylistMessage
import org.oxycblt.auxio.music.rating.Rating
import org.oxycblt.auxio.music.rating.formatMinimum
import org.oxycblt.auxio.music.resolve
import org.oxycblt.auxio.music.tree.PlaylistTreeRepository
import org.oxycblt.auxio.music.tree.describePlaylistPath
import org.oxycblt.auxio.playback.PlaybackDecision
import org.oxycblt.auxio.playback.PlaybackViewModel
import org.oxycblt.auxio.ui.FadingToolbarOffsetListener
import org.oxycblt.auxio.util.collect
import org.oxycblt.auxio.util.collectImmediately
import org.oxycblt.auxio.util.context
import org.oxycblt.auxio.util.getSystemServiceCompat
import org.oxycblt.auxio.util.navigateSafe
import org.oxycblt.auxio.util.safeLaunch
import org.oxycblt.auxio.util.setFullWidthLookup
import org.oxycblt.auxio.util.showToast
import org.oxycblt.musikr.Album
import org.oxycblt.musikr.Artist
import org.oxycblt.musikr.Composer
import org.oxycblt.musikr.CustomValue
import org.oxycblt.musikr.Genre
import org.oxycblt.musikr.Grouping
import org.oxycblt.musikr.Mood
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.playlist.m3u.M3U
import timber.log.Timber as L

/**
 * The [ListFragment] providing search functionality for the music library.
 *
 * @author Alexander Capehart (OxygenCobalt)
 *
 * TODO: Better keyboard management
 */
@AndroidEntryPoint
class SearchFragment : ListFragment<Music, FragmentSearchBinding>() {
    private val searchModel: SearchViewModel by viewModels()
    private val detailModel: DetailViewModel by activityViewModels()
    override val listModel: ListViewModel by activityViewModels()
    override val playbackModel: PlaybackViewModel by activityViewModels()
    override val musicModel: MusicViewModel by activityViewModels()
    @Inject lateinit var musicSettings: MusicSettings
    @Inject lateinit var playlistTreeRepository: PlaylistTreeRepository
    private val searchAdapter =
        SearchAdapter(this) {
            requireContext().describePlaylistPath(playlistTreeRepository.pathOf(it))
        }
    private var getContentLauncher: ActivityResultLauncher<String>? = null
    private var pendingImportTarget: Playlist? = null
    private var imm: InputMethodManager? = null
    private var launchedKeyboard = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterTransition = MaterialSharedAxis(MaterialSharedAxis.Z, true)
        returnTransition = MaterialSharedAxis(MaterialSharedAxis.Z, false)
        exitTransition = MaterialSharedAxis(MaterialSharedAxis.Z, true)
        reenterTransition = MaterialSharedAxis(MaterialSharedAxis.Z, false)
    }

    override fun onCreateBinding(inflater: LayoutInflater) = FragmentSearchBinding.inflate(inflater)

    override fun getSelectionToolbar(binding: FragmentSearchBinding) =
        binding.searchSelectionToolbar

    override fun getSelectableItems() = searchModel.searchResults.value.filterIsInstance<Music>()

    override fun onBindingCreated(binding: FragmentSearchBinding, savedInstanceState: Bundle?) {
        super.onBindingCreated(binding, savedInstanceState)

        imm = binding.context.getSystemServiceCompat(InputMethodManager::class)

        getContentLauncher =
            registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri == null) {
                    L.w("No URI returned from file picker")
                    return@registerForActivityResult
                }

                L.d("Received playlist URI $uri")
                musicModel.importPlaylist(uri, pendingImportTarget)
            }

        // --- UI SETUP ---

        binding.searchAppbar.addOnOffsetChangedListener(
            FadingToolbarOffsetListener(binding.searchToolbar, binding.searchContent),
        )

        binding.searchNormalToolbar.apply {
            // Initialize the current filtering mode.
            setNavigationOnClickListener {
                // Keyboard is no longer needed.
                hideKeyboard()
                findNavController().navigateUp()
            }

            setOnMenuItemClickListener {
                if (it.itemId == R.id.action_tag_match_mode) {
                    searchModel.toggleTagMatchMode()
                    true
                } else {
                    onMenuItemClick(it)
                }
            }
        }

        binding.searchEditText.apply {
            addTextChangedListener { text ->
                // Run the search with the updated text as the query
                searchModel.search(text?.toString()?.trim())
            }

            if (!launchedKeyboard) {
                // Auto-open the keyboard when this view is shown
                L.d("Keyboard is not shown yet")
                showKeyboard(this)
                launchedKeyboard = true
            }
        }

        val filters = searchModel.filters
        binding.searchFilterSongs.isChecked = MusicType.SONGS in filters
        binding.searchFilterAlbums.isChecked = MusicType.ALBUMS in filters
        binding.searchFilterArtists.isChecked = MusicType.ARTISTS in filters
        binding.searchFilterGenres.isChecked = MusicType.GENRES in filters
        binding.searchFilterPlaylists.isChecked = MusicType.PLAYLISTS in filters
        binding.searchFilterComposers.isChecked = MusicType.COMPOSERS in filters
        binding.searchFilterMoods.isChecked = MusicType.MOODS in filters
        binding.searchFilterGroupings.isChecked = MusicType.GROUPINGS in filters
        val customTags = musicSettings.customTags
        for ((chip, tag) in customFilterChips(binding).zip(customTags)) {
            chip.isVisible = tag.enabled
            chip.text = tag.resolveName(requireContext())
            chip.isChecked = tag.enabled && tag.musicType in filters
        }
        binding.searchFilters.apply {
            setOnCheckedStateChangeListener { _, ids ->
                val filters =
                    ids.mapNotNullTo(mutableSetOf()) {
                        when (it) {
                            R.id.search_filter_songs -> MusicType.SONGS
                            R.id.search_filter_albums -> MusicType.ALBUMS
                            R.id.search_filter_artists -> MusicType.ARTISTS
                            R.id.search_filter_genres -> MusicType.GENRES
                            R.id.search_filter_playlists -> MusicType.PLAYLISTS
                            R.id.search_filter_composers -> MusicType.COMPOSERS
                            R.id.search_filter_moods -> MusicType.MOODS
                            R.id.search_filter_groupings -> MusicType.GROUPINGS
                            R.id.search_filter_custom_1 -> MusicType.CUSTOM_1
                            R.id.search_filter_custom_2 -> MusicType.CUSTOM_2
                            R.id.search_filter_custom_3 -> MusicType.CUSTOM_3
                            R.id.search_filter_custom_4 -> MusicType.CUSTOM_4
                            R.id.search_filter_custom_5 -> MusicType.CUSTOM_5
                            R.id.search_filter_custom_6 -> MusicType.CUSTOM_6
                            else -> null
                        }
                    }
                searchModel.updateFilters(filters)
            }
        }

        binding.searchFilterRating.apply {
            updateRatingChip(this)
            setOnClickListener { showRatingMenu(this) }
        }

        binding.searchPickGenres.setOnClickListener { pickTags(TagType.GENRES) }
        binding.searchPickMoods.setOnClickListener { pickTags(TagType.MOODS) }

        binding.searchRecycler.apply {
            adapter = searchAdapter
            (layoutManager as GridLayoutManager).setFullWidthLookup {
                val item =
                    searchModel.searchResults.value.getOrElse(it) {
                        return@setFullWidthLookup false
                    }
                item is PlainDivider || item is PlainHeader
            }
        }

        // --- VIEWMODEL SETUP ---

        collectImmediately(searchModel.tagFilter, ::updateTagFilter)
        collectImmediately(searchModel.searchResults, ::updateSearchResults)
        collectImmediately(listModel.selected, ::updateSelection)
        collect(listModel.menu.flow, ::handleMenu)
        collect(musicModel.playlistDecision.flow, ::handlePlaylistDecision)
        collect(musicModel.playlistMessage.flow, ::handlePlaylistMessage)
        collectImmediately(
            playbackModel.song,
            playbackModel.parent,
            playbackModel.isPlaying,
            ::updatePlayback,
        )
        collect(playbackModel.playbackDecision.flow, ::handlePlaybackDecision)
        collect(detailModel.toShow.flow, ::handleShow)
    }

    override fun onDestroyBinding(binding: FragmentSearchBinding) {
        super.onDestroyBinding(binding)
        binding.searchNormalToolbar.setOnMenuItemClickListener(null)
        binding.searchRecycler.adapter = null
    }

    override fun onRealClick(item: Music) {
        when (item) {
            is Song -> {
                val songs = searchModel.songsToQueue
                if (songs != null && item in songs) {
                    playbackModel.play(item, songs)
                } else {
                    playbackModel.play(item, searchModel.playWith)
                }
            }
            is Album -> detailModel.showAlbum(item)
            is Artist -> detailModel.showArtist(item)
            is Genre -> detailModel.showGenre(item)
            is Composer -> detailModel.showComposer(item)
            is Mood -> detailModel.showMood(item)
            is Grouping -> detailModel.showGrouping(item)
            is CustomValue -> detailModel.showCustomValue(item)
            is Playlist -> detailModel.showPlaylist(item)
        }
    }

    override fun onOpenMenu(item: Music) {
        when (item) {
            is Song -> listModel.openMenu(R.menu.song, item, searchModel.playWith)
            is Album -> listModel.openMenu(R.menu.album, item)
            is Artist -> listModel.openMenu(R.menu.parent, item)
            is Genre -> listModel.openMenu(R.menu.parent, item)
            is Composer -> listModel.openMenu(R.menu.parent, item)
            is Mood -> listModel.openMenu(R.menu.parent, item)
            is Grouping -> listModel.openMenu(R.menu.parent, item)
            is CustomValue -> listModel.openMenu(R.menu.parent, item)
            is Playlist -> listModel.openMenu(R.menu.playlist, item)
        }
    }

    private fun pickTags(type: TagType) {
        if (childFragmentManager.findFragmentByTag(TagFilterDialog.TAG) != null) return
        hideKeyboard()
        TagFilterDialog.from(type).show(childFragmentManager, TagFilterDialog.TAG)
    }

    private fun updateTagFilter(filter: TagFilter) {
        val binding = requireBinding()

        // Only one type of tag can be used at a time, so gray out the other one.
        binding.searchPickGenres.isEnabled = !filter.isActive || filter.type == TagType.GENRES
        binding.searchPickMoods.isEnabled = !filter.isActive || filter.type == TagType.MOODS

        // Picked tags only find songs and artists. Other chips that are not music types (not
        // checkable) keep working.
        for (chip in binding.searchFilters.children.filterIsInstance<Chip>()) {
            chip.isEnabled =
                !filter.isActive ||
                    !chip.isCheckable ||
                    chip.id == R.id.search_filter_songs ||
                    chip.id == R.id.search_filter_artists
        }

        binding.searchNormalToolbar.menu.findItem(R.id.action_tag_match_mode).apply {
            isVisible = filter.picked.size > 1
            setTitle(
                when (filter.mode) {
                    TagMatchMode.ALL -> R.string.lbl_match_all
                    TagMatchMode.ANY -> R.string.lbl_match_any
                },
            )
        }

        // Show the picked tags behind the two chips that pick them. Tapping one removes it.
        binding.searchTags.children
            .filter { it != binding.searchPickGenres && it != binding.searchPickMoods }
            .toList()
            .forEach { binding.searchTags.removeView(it) }
        for (tag in searchModel.tagsOf(filter.type).filter { it.uid in filter.picked }) {
            val chip =
                layoutInflater.inflate(R.layout.item_tag_chip, binding.searchTags, false) as Chip
            val remove = View.OnClickListener {
                searchModel.pickTags(filter.type, filter.picked - tag.uid)
            }
            chip.text = tag.name.resolve(requireContext())
            chip.setOnClickListener(remove)
            chip.setOnCloseIconClickListener(remove)
            binding.searchTags.addView(chip)
        }
    }

    private fun updateSearchResults(results: List<Item>) {
        val binding = requireBinding()
        // Don't show the RecyclerView (and it's stray overscroll effects) when there
        // are no results.
        binding.searchRecycler.isInvisible = results.isEmpty()
        searchAdapter.update(results.toMutableList(), null) {
            // I would make it so that the position is only scrolled back to the top when
            // the query actually changes instead of once every re-creation event, but sadly
            // that doesn't seem possible.
            L.d("Update finished, scrolling to top")
            binding.searchRecycler.scrollToPosition(0)
            if (results.isEmpty()) {
                // Expand the appbar when we no longer have results.
                // This way the user can't softlock themselves by scrolling then
                // switching to an empty-result query.
                binding.searchAppbar.expandWithScrollingRecycler()
            }
        }
    }

    private fun handleShow(show: Show?) {
        when (show) {
            is Show.SongDetails -> {
                L.d("Navigating to ${show.song}")
                findNavController().navigateSafe(SearchFragmentDirections.showSong(show.song.uid))
            }
            is Show.SongAlbumDetails -> {
                L.d("Navigating to the album of ${show.song}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showAlbum(show.song.album.uid))
            }
            is Show.AlbumDetails -> {
                L.d("Navigating to ${show.album}")
                findNavController().navigateSafe(SearchFragmentDirections.showAlbum(show.album.uid))
            }
            is Show.ArtistDetails -> {
                L.d("Navigating to ${show.artist}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showArtist(show.artist.uid))
            }
            is Show.SongArtistDecision -> {
                L.d("Navigating to artist choices for ${show.song}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showArtistChoices(show.song.uid))
            }
            is Show.AlbumArtistDecision -> {
                L.d("Navigating to artist choices for ${show.album}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showArtistChoices(show.album.uid))
            }
            is Show.ComposerDetails -> {
                L.d("Navigating to ${show.composer}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showComposer(show.composer.uid))
            }
            is Show.MoodDetails -> {
                L.d("Navigating to ${show.mood}")
                findNavController().navigateSafe(SearchFragmentDirections.showMood(show.mood.uid))
            }
            is Show.GroupingDetails -> {
                L.d("Navigating to ${show.grouping}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showGrouping(show.grouping.uid))
            }
            is Show.CustomValueDetails -> {
                L.d("Navigating to ${show.customValue}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showCustomValue(show.customValue.uid))
            }
            is Show.GenreDetails -> {
                L.d("Navigating to ${show.genre}")
                findNavController().navigateSafe(SearchFragmentDirections.showGenre(show.genre.uid))
            }
            is Show.PlaylistDetails -> {
                L.d("Navigating to ${show.playlist}")
                findNavController()
                    .navigateSafe(SearchFragmentDirections.showPlaylist(show.playlist.uid))
            }
            null -> {}
        }

        // Keyboard is no longer needed.
        hideKeyboard()
    }

    private fun handleMenu(menu: Menu?) {
        if (menu == null) return
        val directions =
            when (menu) {
                is Menu.ForSong -> SearchFragmentDirections.openSongMenu(menu.parcel)
                is Menu.ForAlbum -> SearchFragmentDirections.openAlbumMenu(menu.parcel)
                is Menu.ForArtist -> SearchFragmentDirections.openArtistMenu(menu.parcel)
                is Menu.ForComposer -> SearchFragmentDirections.openComposerMenu(menu.parcel)
                is Menu.ForMood -> SearchFragmentDirections.openMoodMenu(menu.parcel)
                is Menu.ForGrouping -> SearchFragmentDirections.openGroupingMenu(menu.parcel)
                is Menu.ForCustomValue -> SearchFragmentDirections.openCustomValueMenu(menu.parcel)
                is Menu.ForGenre -> SearchFragmentDirections.openGenreMenu(menu.parcel)
                is Menu.ForPlaylist -> SearchFragmentDirections.openPlaylistMenu(menu.parcel)
                is Menu.ForSelection -> SearchFragmentDirections.openSelectionMenu(menu.parcel)
            }
        findNavController().navigateSafe(directions)
        // Keyboard is no longer needed.
        hideKeyboard()
    }

    private fun updateSelection(selected: List<Music>) {
        searchAdapter.setSelected(selected.toSet())
        val binding = requireBinding()
        if (selected.isNotEmpty()) {
            binding.searchSelectionToolbar.title = getString(R.string.fmt_selected, selected.size)
            if (binding.searchToolbar.setVisible(R.id.search_selection_toolbar)) {
                // New selection started, show the keyboard to make selection easier and
                // restore the appbar as well
                L.d("Significant selection occurred, hiding keyboard & expanding AppBar")
                hideKeyboard()
                binding.searchAppbar.expandWithScrollingRecycler()
            }
        } else {
            binding.searchToolbar.setVisible(R.id.search_normal_toolbar)
        }
    }

    private fun handlePlaylistDecision(decision: PlaylistDecision?) {
        if (decision == null) return
        val directions =
            when (decision) {
                is PlaylistDecision.Import -> {
                    L.d("Importing playlist")
                    pendingImportTarget = decision.target
                    requireNotNull(getContentLauncher) {
                            "Content picker launcher was not available"
                        }
                        .safeLaunch(requireContext(), M3U.MIME_TYPE)
                    musicModel.playlistDecision.consume()
                    return
                }
                is PlaylistDecision.Rename -> {
                    L.d("Renaming ${decision.playlist}")
                    SearchFragmentDirections.renamePlaylist(
                        decision.playlist.uid,
                        decision.template,
                        decision.applySongs.map { it.uid }.toTypedArray(),
                        decision.reason,
                    )
                }
                is PlaylistDecision.Delete -> {
                    L.d("Deleting ${decision.playlists.size} playlists")
                    SearchFragmentDirections.deletePlaylist(
                        decision.playlists.map { it.uid }.toTypedArray()
                    )
                }
                is PlaylistDecision.Export -> {
                    L.d("Exporting ${decision.playlist}")
                    SearchFragmentDirections.exportPlaylist(decision.playlist.uid)
                }
                is PlaylistDecision.Add -> {
                    L.d("Adding ${decision.songs.size} to a playlist")
                    SearchFragmentDirections.addToPlaylist(
                        decision.songs.map { it.uid }.toTypedArray(),
                    )
                }
                is PlaylistDecision.New -> {
                    L.d("Creating new playlist")
                    SearchFragmentDirections.newPlaylist(
                        decision.songs.map { it.uid }.toTypedArray(),
                        decision.template,
                        decision.reason,
                        decision.parent?.uid,
                    )
                }
            }
        findNavController().navigateSafe(directions)
    }

    private fun handlePlaylistMessage(message: PlaylistMessage?) {
        if (message == null) return
        requireContext().showToast(message.stringRes)
        musicModel.playlistMessage.consume()
    }

    private fun updatePlayback(song: Song?, parent: MusicParent?, isPlaying: Boolean) {
        searchAdapter.setPlaying(parent ?: song, isPlaying)
    }

    private fun handlePlaybackDecision(decision: PlaybackDecision?) {
        if (decision == null) return
        val directions =
            when (decision) {
                is PlaybackDecision.PlayFromArtist -> {
                    L.d("Launching play from artist dialog for $decision")
                    SearchFragmentDirections.playFromArtist(decision.song.uid)
                }
                is PlaybackDecision.PlayFromGenre -> {
                    L.d("Launching play from artist dialog for $decision")
                    SearchFragmentDirections.playFromGenre(decision.song.uid)
                }
            }
        findNavController().navigateSafe(directions)
    }

    /**
     * Safely focus the keyboard on a particular [View].
     *
     * @param view The [View] to focus the keyboard on.
     */
    private fun showKeyboard(view: View) {
        L.d("Launching keyboard")
        view.apply {
            requestFocus()
            postDelayed(200) {
                requireNotNull(imm) { "InputMethodManager was not available" }
                    .showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    /** Safely hide the keyboard from this view. */
    private fun hideKeyboard() {
        L.d("Hiding keyboard")
        requireNotNull(imm) { "InputMethodManager was not available" }
            .hideSoftInputFromWindow(requireView().windowToken, InputMethodManager.HIDE_NOT_ALWAYS)
    }

    private fun updateRatingChip(chip: Chip) {
        val minRating = searchModel.minRating
        chip.text = minRating?.formatMinimum(chip.context) ?: getString(R.string.lbl_rating)
    }

    private fun showRatingMenu(chip: Chip) {
        PopupMenu(chip.context, chip).apply {
            menu.add(android.view.Menu.NONE, 0, 0, R.string.lbl_any_rating)
            for (halfStars in 1..Rating.MAX_HALF_STARS) {
                val rating = requireNotNull(Rating.fromHalfStars(halfStars))
                menu.add(
                    android.view.Menu.NONE,
                    halfStars,
                    halfStars,
                    rating.formatMinimum(chip.context),
                )
            }
            setOnMenuItemClickListener { item ->
                searchModel.updateMinRating(Rating.fromHalfStars(item.itemId))
                updateRatingChip(chip)
                true
            }
            show()
        }
    }

    private fun customFilterChips(binding: FragmentSearchBinding) =
        listOf(
            binding.searchFilterCustom1,
            binding.searchFilterCustom2,
            binding.searchFilterCustom3,
            binding.searchFilterCustom4,
            binding.searchFilterCustom5,
            binding.searchFilterCustom6,
        )
}
