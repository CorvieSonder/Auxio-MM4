/*
 * Copyright (c) 2023 Auxio Project
 * PlaylistSortDialog.kt is part of Auxio.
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
 
package org.oxycblt.auxio.home.sort

import android.os.Bundle
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import dagger.hilt.android.AndroidEntryPoint
import org.oxycblt.auxio.databinding.DialogSortBinding
import org.oxycblt.auxio.home.HomeViewModel
import org.oxycblt.auxio.home.PlaylistType
import org.oxycblt.auxio.list.sort.Sort
import org.oxycblt.auxio.list.sort.SortDialog

/**
 * A [SortDialog] that controls the [Sort] of [HomeViewModel.playlistList] and the types of playlist
 * shown in it.
 *
 * @author Alexander Capehart (OxygenCobalt)
 */
@AndroidEntryPoint
class PlaylistSortDialog : SortDialog() {
    private val homeModel: HomeViewModel by activityViewModels()

    override fun onBindingCreated(binding: DialogSortBinding, savedInstanceState: Bundle?) {
        binding.sortPlaylistTypes.isVisible = true
        val hidden = homeModel.hiddenPlaylistTypes
        for (type in PlaylistType.entries) {
            binding.chipOf(type).apply {
                isChecked = type !in hidden
                setOnCheckedChangeListener { _, _ -> updateButtons() }
            }
        }
        super.onBindingCreated(binding, savedInstanceState)
    }

    override fun getInitialSort() = homeModel.playlistSort

    override fun applyChosenSort(sort: Sort) {
        homeModel.applyPlaylistSort(sort)
    }

    override fun applyOtherOptions() {
        homeModel.applyHiddenPlaylistTypes(getHiddenTypes())
    }

    override fun hasOtherChanges() = getHiddenTypes() != homeModel.hiddenPlaylistTypes

    // Hiding every type would only leave an empty tab.
    override fun areOtherOptionsValid() = getHiddenTypes().size < PlaylistType.entries.size

    override fun getModeChoices() =
        listOf(Sort.Mode.ByName, Sort.Mode.ByDuration, Sort.Mode.ByCount)

    private fun getHiddenTypes(): Set<PlaylistType> {
        val binding = requireBinding()
        return PlaylistType.entries.filterNotTo(mutableSetOf()) { binding.chipOf(it).isChecked }
    }

    private fun DialogSortBinding.chipOf(type: PlaylistType) =
        when (type) {
            PlaylistType.AUTO -> sortTypeAuto
            PlaylistType.SMART -> sortTypeSmart
            PlaylistType.LIBRARY -> sortTypeLibrary
            PlaylistType.NORMAL -> sortTypeNormal
        }
}
