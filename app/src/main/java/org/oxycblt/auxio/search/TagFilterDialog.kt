/*
 * Copyright (c) 2026 Auxio Project
 * TagFilterDialog.kt is part of Auxio.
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
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.DialogTagFilterBinding
import org.oxycblt.auxio.music.resolve
import org.oxycblt.auxio.ui.ViewBindingMaterialDialogFragment
import org.oxycblt.musikr.Music

/**
 * A [ViewBindingMaterialDialogFragment] that picks the genres or moods to search for. Must be shown
 * as a child of [SearchFragment]. Use [from] to create an instance.
 */
@AndroidEntryPoint
class TagFilterDialog : ViewBindingMaterialDialogFragment<DialogTagFilterBinding>() {
    private val searchModel: SearchViewModel by viewModels({ requireParentFragment() })
    private val type by lazy { TagType.entries[requireArguments().getInt(ARG_TYPE)] }
    private val picked = mutableSetOf<Music.UID>()

    override fun onCreateBinding(inflater: LayoutInflater) =
        DialogTagFilterBinding.inflate(inflater)

    override fun onConfigDialog(builder: AlertDialog.Builder) {
        builder
            .setTitle(
                when (type) {
                    TagType.GENRES -> R.string.lbl_pick_genres
                    TagType.MOODS -> R.string.lbl_pick_moods
                },
            )
            .setPositiveButton(R.string.lbl_ok) { _, _ -> searchModel.pickTags(type, picked) }
            .setNegativeButton(R.string.lbl_cancel, null)
            .setNeutralButton(R.string.lbl_clear_picked) { _, _ ->
                searchModel.pickTags(type, emptySet())
            }
    }

    override fun onBindingCreated(binding: DialogTagFilterBinding, savedInstanceState: Bundle?) {
        picked.clear()
        val saved = savedInstanceState?.getStringArray(KEY_PICKED)
        if (saved != null) {
            saved.mapNotNullTo(picked) { Music.UID.fromString(it) }
        } else {
            val current = searchModel.tagFilter.value
            if (current.type == type) picked.addAll(current.picked)
        }

        val choices =
            searchModel.tagsOf(type).map {
                TagChoice(it.uid, it.name.resolve(requireContext()), it.songs.size)
            }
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

    companion object {
        const val TAG = "TagFilterDialog"
        private const val ARG_TYPE = "type"
        private const val KEY_PICKED = "picked"

        /**
         * Create a new instance.
         *
         * @param type The type of tag to pick.
         */
        fun from(type: TagType) =
            TagFilterDialog().apply { arguments = bundleOf(ARG_TYPE to type.ordinal) }
    }
}
