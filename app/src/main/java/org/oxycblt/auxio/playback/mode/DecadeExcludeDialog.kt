/*
 * Copyright (c) 2026 Auxio Project
 * DecadeExcludeDialog.kt is part of Auxio.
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
 
package org.oxycblt.auxio.playback.mode

import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.addTextChangedListener
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.DialogTagFilterBinding
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.music.resolve
import org.oxycblt.auxio.search.TagChoice
import org.oxycblt.auxio.search.TagChoiceAdapter
import org.oxycblt.auxio.ui.ViewBindingMaterialDialogFragment
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.tag.Name

/** Picks the genres and moods that [QueueMode.DECADE_SHUFFLE] never adds songs of. */
@AndroidEntryPoint
class DecadeExcludeDialog : ViewBindingMaterialDialogFragment<DialogTagFilterBinding>() {
    @Inject lateinit var store: QueueModeStore
    @Inject lateinit var musicRepository: MusicRepository
    private val picked = mutableSetOf<Music.UID>()

    override fun onCreateBinding(inflater: LayoutInflater) =
        DialogTagFilterBinding.inflate(inflater)

    override fun onConfigDialog(builder: AlertDialog.Builder) {
        builder
            .setTitle(R.string.set_decade_exclude)
            .setPositiveButton(R.string.lbl_ok) { _, _ -> store.decadeExcluded = picked }
            .setNegativeButton(R.string.lbl_cancel, null)
            .setNeutralButton(R.string.lbl_clear_picked) { _, _ ->
                store.decadeExcluded = emptySet()
            }
    }

    override fun onBindingCreated(binding: DialogTagFilterBinding, savedInstanceState: Bundle?) {
        picked.clear()
        val saved = savedInstanceState?.getStringArray(KEY_PICKED)
        if (saved != null) {
            saved.mapNotNullTo(picked) { Music.UID.fromString(it) }
        } else {
            picked.addAll(store.decadeExcluded)
        }

        val library = musicRepository.library
        val genres =
            library
                ?.genres
                .orEmpty()
                .filter { it.name is Name.Known }
                .map {
                    TagChoice(it.uid, it.name.resolve(requireContext()), it.songs.size)
                }
        val moods =
            library
                ?.moods
                .orEmpty()
                .filter { it.name is Name.Known }
                .map {
                    val name =
                        getString(R.string.fmt_mood_choice, it.name.resolve(requireContext()))
                    TagChoice(it.uid, name, it.songs.size)
                }
        // Show the picked tags first, so that they are easy to find again.
        val choices =
            (genres.sortedBy { it.name.lowercase() } + moods.sortedBy { it.name.lowercase() })
                .sortedByDescending { it.uid in picked }
        val choiceAdapter = TagChoiceAdapter(picked)
        fun narrow(text: String) {
            choiceAdapter.update(choices.filter { it.name.contains(text, ignoreCase = true) })
        }
        binding.tagChoices.adapter = choiceAdapter
        binding.tagNarrow.addTextChangedListener { narrow(it?.toString()?.trim().orEmpty()) }
        narrow(binding.tagNarrow.text?.toString()?.trim().orEmpty())
    }

    override fun onDestroyBinding(binding: DialogTagFilterBinding) {
        binding.tagChoices.adapter = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArray(KEY_PICKED, picked.map { it.toString() }.toTypedArray())
    }

    private companion object {
        const val KEY_PICKED = "picked"
    }
}
