/*
 * Copyright (c) 2026 Auxio Project
 * QueueModeMenus.kt is part of Auxio.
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

import android.view.View
import androidx.annotation.StringRes
import com.google.android.material.button.MaterialButton
import org.oxycblt.auxio.R
import org.oxycblt.auxio.playback.state.RepeatMode

/**
 * Show the menu of a repeat button, with every [RepeatMode] and the [QueueMode]s that do not
 * replace songs.
 *
 * @param anchor The button to show the menu at.
 */
fun QueueModeViewModel.openRepeatMenu(anchor: View) {
    val activeMode = mode.value?.takeUnless { it.replaces }
    val repeats =
        RepeatMode.entries.map {
            Choice(it.title, activeMode == null && it == repeatMode) { pick(it) }
        }
    val modes =
        QueueMode.entries
            .filter { !it.replaces }
            .map {
                Choice(it.title, it == activeMode) { pick(it) }
            }
    anchor.showChoices(repeats + modes)
}

/**
 * Show the menu of a shuffle button, with the options that change how songs are shuffled.
 *
 * @param anchor The button to show the menu at.
 */
fun QueueModeViewModel.openShuffleMenu(anchor: View) {
    val between = everyOther.value
    val isSpaced = spaced.value
    val activeMode = mode.value?.takeIf { it.replaces }
    val plain = !between && activeMode == null
    val modes =
        QueueMode.entries
            .filter { it.replaces }
            .map {
                Choice(it.title, it == activeMode) { pick(it) }
            }
    anchor.showChoices(
        listOf(
            Choice(R.string.lbl_shuffle_off, plain && !isShuffled) { pickShuffle(false) },
            Choice(R.string.lbl_shuffle, plain && isShuffled && !isSpaced) { pickShuffle(true) },
            Choice(R.string.lbl_spaced_shuffle, plain && isSpaced) { pickSpaced() },
            Choice(R.string.lbl_every_other_shuffle, between) { pickEveryOther() },
        ) + modes,
    )
}

/** Show the active [RepeatMode] or [QueueMode] on a repeat button. */
fun MaterialButton.showRepeat(repeatMode: RepeatMode, mode: QueueMode?) {
    val shown = mode?.takeUnless { it.replaces }
    setIconResource(shown?.icon ?: repeatMode.icon)
    isChecked = shown != null || repeatMode != RepeatMode.NONE
    contentDescription =
        shown?.let { context.getString(it.title) } ?: context.getString(R.string.desc_change_repeat)
}

/**
 * Show whether shuffle, spaced shuffle, playing random songs in between or a [QueueMode] that
 * replaces songs is on, on a shuffle button.
 */
fun MaterialButton.showShuffle(
    isShuffled: Boolean,
    everyOther: Boolean,
    spaced: Boolean,
    mode: QueueMode?,
) {
    val shown = mode?.takeIf { it.replaces }
    setIconResource(
        when {
            shown != null -> shown.icon
            everyOther -> R.drawable.ic_every_other_shuffle_24
            spaced -> R.drawable.ic_spaced_shuffle_24
            else -> R.drawable.sel_shuffle_state_24
        },
    )
    isChecked = isShuffled || everyOther || shown != null
    contentDescription = context.getString(shown?.title ?: R.string.desc_shuffle)
}

private val RepeatMode.title: Int
    @StringRes
    get() =
        when (this) {
            RepeatMode.NONE -> R.string.lbl_repeat_off
            RepeatMode.ALL -> R.string.lbl_repeat_queue
            RepeatMode.TRACK -> R.string.lbl_repeat_song
        }
