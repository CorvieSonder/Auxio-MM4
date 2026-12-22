/*
 * Copyright (c) 2026 Auxio Project
 * TagChoiceAdapter.kt is part of Auxio.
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

import android.annotation.SuppressLint
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.ItemTagChoiceBinding
import org.oxycblt.auxio.util.context
import org.oxycblt.auxio.util.inflater
import org.oxycblt.musikr.Music

/**
 * A tag that can be picked in [TagFilterDialog].
 *
 * @param uid The [Music.UID] of the tag.
 * @param name The name to show.
 * @param count The amount of songs with the tag.
 */
data class TagChoice(val uid: Music.UID, val name: String, val count: Int)

/**
 * Shows [TagChoice]s as a list of checkboxes.
 *
 * @param picked The picked tags. Changed when a checkbox is tapped.
 */
class TagChoiceAdapter(private val picked: MutableSet<Music.UID>) :
    RecyclerView.Adapter<TagChoiceViewHolder>() {
    private var choices = listOf<TagChoice>()

    override fun getItemCount() = choices.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        TagChoiceViewHolder(
            ItemTagChoiceBinding.inflate(parent.context.inflater, parent, false),
        )

    override fun onBindViewHolder(holder: TagChoiceViewHolder, position: Int) {
        holder.bind(choices[position], picked)
    }

    /** Replace the shown choices. */
    @SuppressLint("NotifyDataSetChanged")
    fun update(newChoices: List<TagChoice>) {
        choices = newChoices
        notifyDataSetChanged()
    }
}

/** Displays one [TagChoice]. */
class TagChoiceViewHolder(private val binding: ItemTagChoiceBinding) :
    RecyclerView.ViewHolder(binding.root) {
    fun bind(choice: TagChoice, picked: MutableSet<Music.UID>) {
        binding.root.apply {
            // Remove the listener of the previous choice before changing the checkbox.
            setOnCheckedChangeListener(null)
            text = context.getString(R.string.fmt_tag_choice, choice.name, choice.count)
            isChecked = choice.uid in picked
            setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) picked.add(choice.uid) else picked.remove(choice.uid)
            }
        }
    }
}
