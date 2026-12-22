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
 * Show the menu of a repeat button, with every [RepeatMode] and [QueueMode].
 *
 * @param anchor The button to show the menu at.
 */
fun QueueModeViewModel.openRepeatMenu(anchor: View) {
    val activeMode = mode.value
    val repeats =
        RepeatMode.entries.map {
            Choice(it.title, activeMode == null && it == repeatMode) { pick(it) }
        }
    val modes = QueueMode.entries.map { Choice(it.title, it == activeMode) { pick(it) } }
    anchor.showChoices(repeats + modes)
}

/**
 * Show the menu of a shuffle button, with the options that change how songs are shuffled.
 *
 * @param anchor The button to show the menu at.
 */
fun QueueModeViewModel.openShuffleMenu(anchor: View) {
    val between = everyOther.value
    anchor.showChoices(
        listOf(
            Choice(R.string.lbl_shuffle_off, !between && !isShuffled) { pickShuffle(false) },
            Choice(R.string.lbl_shuffle, !between && isShuffled) { pickShuffle(true) },
            Choice(R.string.lbl_shuffle_shortcut_long, false) { shuffleAll() },
            Choice(R.string.lbl_every_other_shuffle, between) { pickEveryOther() },
        ),
    )
}

/** Show the active [RepeatMode] or [QueueMode] on a repeat button. */
fun MaterialButton.showRepeat(repeatMode: RepeatMode, mode: QueueMode?) {
    setIconResource(mode?.icon ?: repeatMode.icon)
    isChecked = mode != null || repeatMode != RepeatMode.NONE
    contentDescription =
        mode?.let { context.getString(it.title) } ?: context.getString(R.string.desc_change_repeat)
}

/** Show whether shuffle and playing random songs in between are on, on a shuffle button. */
fun MaterialButton.showShuffle(isShuffled: Boolean, everyOther: Boolean) {
    setIconResource(
        if (everyOther) R.drawable.ic_every_other_shuffle_24 else R.drawable.sel_shuffle_state_24,
    )
    isChecked = isShuffled || everyOther
}

private val RepeatMode.title: Int
    @StringRes
    get() =
        when (this) {
            RepeatMode.NONE -> R.string.lbl_repeat_off
            RepeatMode.ALL -> R.string.lbl_repeat_queue
            RepeatMode.TRACK -> R.string.lbl_repeat_song
        }
