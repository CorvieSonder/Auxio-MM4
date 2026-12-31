/*
 * Copyright (c) 2026 Auxio Project
 * GenreEditDialog.kt is part of Auxio.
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

import android.os.Bundle
import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.DialogGenreEditBinding
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.music.MusicViewModel
import org.oxycblt.auxio.music.write.NameChange
import org.oxycblt.auxio.music.write.TagWriteSettings
import org.oxycblt.auxio.ui.ViewBindingMaterialDialogFragment
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.tag.Name

/**
 * A [ViewBindingMaterialDialogFragment] that adds and removes genres on one or more [Song]s. The
 * genres are kept in the app, and only written into the audio files if that is turned on. Use
 * [from] to create an instance.
 */
@AndroidEntryPoint
class GenreEditDialog : ViewBindingMaterialDialogFragment<DialogGenreEditBinding>() {
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var genreRepository: GenreRepository
    @Inject lateinit var tagWriteSettings: TagWriteSettings
    private val musicModel: MusicViewModel by activityViewModels()

    /** The chosen state of each genre shown, in the order shown. */
    private val genres = mutableListOf<GenreChoice>()

    /**
     * Whether a genre was tapped since the text field was last empty, which means that the text was
     * only used to find it.
     */
    private var hasTapped = false

    private val songs: List<Song> by lazy {
        val library = musicRepository.library
        requireArguments().getStringArray(ARG_SONG_UIDS).orEmpty().mapNotNull { uid ->
            Music.UID.fromString(uid)?.let { library?.findSong(it) }
        }
    }

    override fun onCreateBinding(inflater: LayoutInflater) =
        DialogGenreEditBinding.inflate(inflater)

    override fun onConfigDialog(builder: AlertDialog.Builder) {
        val songs = songs
        builder
            .setTitle(
                if (songs.size > 1) getString(R.string.fmt_edit_genres_songs, songs.size)
                else getString(R.string.lbl_edit_genres),
            )
            // Set in onStart, as the dialog has to stay open if the typed text is unclear.
            .setPositiveButton(R.string.lbl_ok, null)
        if (songs.any { genreRepository.isEdited(it) }) {
            builder.setNeutralButton(R.string.lbl_moods_reset) { _, _ ->
                musicModel.editGenres(songs, null)
            }
        }
    }

    override fun onBindingCreated(binding: DialogGenreEditBinding, savedInstanceState: Bundle?) {
        val songs = songs
        if (songs.isEmpty()) {
            // The songs are gone, there is nothing left to edit.
            dismiss()
            return
        }
        binding.genreWriteNote.isVisible = tagWriteSettings.writeToFiles

        val counts = mutableMapOf<String, Int>()
        val names = mutableMapOf<String, String>()
        for (genre in musicRepository.library?.genres.orEmpty()) {
            // Skip the placeholder for songs without a genre.
            val name = (genre.name as? Name.Known)?.raw ?: continue
            counts[name.lowercase()] = genre.songs.size
            names[name.lowercase()] = name
        }
        val songGenres = songs.map { song ->
            song.genreNames().mapTo(mutableSetOf()) { it.lowercase() }
        }

        genres.clear()
        for ((key, name) in names.entries.sortedBy { it.key }) {
            val have = songGenres.count { key in it }
            val initial =
                when (have) {
                    0 -> State.NONE
                    songs.size -> State.ALL
                    else -> State.SOME
                }
            genres.add(GenreChoice(name, counts[key] ?: 0, initial, initial))
        }

        // There can be many genres, so show the ones that are already used first.
        genres.sortBy { it.initial == State.NONE }

        savedInstanceState?.let { restore(it) }
        genres.forEach { addChip(it) }

        binding.genreAdd.setOnClickListener { addTyped() }
        binding.genreNew.doAfterTextChanged {
            if (it.isNullOrBlank()) hasTapped = false
            binding.genreNewContainer.error = null
            narrow(it?.toString().orEmpty())
        }
        binding.genreNew.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addTyped()
                true
            } else {
                false
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (requireDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (apply()) dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_TAPPED, hasTapped)
        outState.putStringArray(KEY_NEW, genres.filter { it.isNew }.map { it.name }.toTypedArray())
        outState.putStringArray(KEY_NAMES, genres.map { it.name }.toTypedArray())
        outState.putIntArray(KEY_STATES, genres.map { it.state.ordinal }.toIntArray())
    }

    private fun restore(state: Bundle) {
        hasTapped = state.getBoolean(KEY_TAPPED)
        for (name in state.getStringArray(KEY_NEW).orEmpty()) {
            genres.add(GenreChoice(name, 0, State.NONE, State.ALL, isNew = true))
        }
        val names = state.getStringArray(KEY_NAMES).orEmpty()
        val states = state.getIntArray(KEY_STATES) ?: IntArray(0)
        names.zip(states.toList()).forEach { (name, ordinal) ->
            genres.find { it.name == name }?.state = State.entries[ordinal]
        }
    }

    private fun addTyped() {
        val binding = requireBinding()
        val name = typed()
        if (name.isEmpty()) return
        binding.genreNew.text = null
        // Reuse the existing spelling of a genre that only differs in letter case.
        val existing = genres.find { it.name.equals(name, ignoreCase = true) }
        if (existing != null) {
            existing.state = State.ALL
            binding.genreChips.findViewWithTag<Chip>(existing)?.let {
                bindChip(it, existing)
                // To the start, as it can be far out of view.
                binding.genreChips.removeView(it)
                binding.genreChips.addView(it, 0)
            }
            return
        }
        val choice = GenreChoice(name, 0, State.NONE, State.ALL, isNew = true)
        genres.add(choice)
        // At the start, as the end can be far out of view.
        addChip(choice, 0)
    }

    private fun typed() =
        requireBinding().genreNew.text?.toString()?.trim()?.replace("\n", " ").orEmpty()

    /** Only show the genres that contain the typed text. */
    private fun narrow(typed: String) {
        val query = typed.trim()
        for (chip in requireBinding().genreChips.children) {
            val choice = chip.tag as GenreChoice
            chip.isVisible = choice.name.contains(query, ignoreCase = true)
        }
    }

    private fun addChip(choice: GenreChoice, index: Int = -1) {
        val binding = requireBinding()
        val chip =
            layoutInflater.inflate(R.layout.item_mood_chip, binding.genreChips, false) as Chip
        chip.tag = choice
        chip.text =
            if (choice.isNew) getString(R.string.fmt_mood_chip_new, choice.name)
            else getString(R.string.fmt_mood_chip, choice.name, choice.count)
        bindChip(chip, choice)
        chip.setOnClickListener {
            choice.state = choice.next()
            hasTapped = typed().isNotEmpty()
            bindChip(chip, choice)
        }
        binding.genreChips.addView(chip, index)
    }

    private fun bindChip(chip: Chip, choice: GenreChoice) {
        chip.isChecked = choice.state != State.NONE
        chip.setCheckedIconResource(
            if (choice.state == State.SOME) R.drawable.ic_mood_partial_20
            else R.drawable.ic_check_20,
        )
    }

    /** Save the genres. Returns false if the user has to decide about the typed text first. */
    private fun apply(): Boolean {
        val onAll = genres.filter { it.state == State.ALL }
        when (TypedGenre.of(typed(), genres.map { it.name }, onAll.map { it.name }, hasTapped)) {
            TypedGenre.IGNORE -> {}
            TypedGenre.ADD -> addTyped()
            TypedGenre.UNCLEAR -> {
                requireBinding().genreNewContainer.error = getString(R.string.err_genre_unclear)
                return false
            }
        }
        val add = genres.filter { it.state == State.ALL && it.state != it.initial }
        val remove = genres.filter { it.state == State.NONE && it.state != it.initial }
        val change = NameChange(add.map { it.name }, remove.mapTo(mutableSetOf()) { it.name })
        musicModel.editGenres(songs, change)
        return true
    }

    private fun Song.genreNames() = genres.mapNotNull { (it.name as? Name.Known)?.raw }

    private enum class State {
        NONE,
        SOME,
        ALL,
    }

    /**
     * A genre shown in the dialog.
     *
     * @param initial The state before any edits. [State.SOME] means only some songs have it.
     * @param state The chosen state.
     */
    private class GenreChoice(
        val name: String,
        val count: Int,
        val initial: State,
        var state: State,
        val isNew: Boolean = false,
    ) {
        /** Tapping cycles through add to all, remove from all, and leaving it as it was. */
        fun next() =
            when (state) {
                State.SOME -> State.ALL
                State.ALL -> State.NONE
                State.NONE -> if (initial == State.SOME) State.SOME else State.ALL
            }
    }

    companion object {
        const val TAG = "GenreEditDialog"
        private const val ARG_SONG_UIDS = "song_uids"
        private const val KEY_TAPPED = "tapped"
        private const val KEY_NEW = "new_genres"
        private const val KEY_NAMES = "genre_names"
        private const val KEY_STATES = "genre_states"

        /**
         * Create a new instance.
         *
         * @param songs The [Song]s to edit.
         * @return A new instance.
         */
        fun from(songs: List<Song>) =
            GenreEditDialog().apply {
                arguments =
                    bundleOf(ARG_SONG_UIDS to songs.map { it.uid.toString() }.toTypedArray())
            }
    }
}
