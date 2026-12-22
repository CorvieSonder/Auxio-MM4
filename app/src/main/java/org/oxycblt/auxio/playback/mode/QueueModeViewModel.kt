/*
 * Copyright (c) 2026 Auxio Project
 * QueueModeViewModel.kt is part of Auxio.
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

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import org.oxycblt.auxio.playback.state.DeferredPlayback
import org.oxycblt.auxio.playback.state.PlaybackStateManager
import org.oxycblt.auxio.playback.state.RepeatMode
import org.oxycblt.auxio.util.Event

/** A [ViewModel] that shows and changes the [QueueMode]. */
@HiltViewModel
class QueueModeViewModel
@Inject
constructor(
    private val controller: QueueModeController,
    private val playbackManager: PlaybackStateManager,
) : ViewModel() {
    /** The active [QueueMode], or null if there is none. */
    val mode: StateFlow<QueueMode?> = controller.mode

    /** Whether a random song is played between the songs of the queue. */
    val everyOther: StateFlow<Boolean> = controller.everyOther

    /** The songs that were added to the current queue. */
    val added: StateFlow<AddedSongs> = controller.added

    /** Something to tell the user about the modes. */
    val message: Event<QueueModeMessage> = controller.message

    /** The current [RepeatMode]. */
    val repeatMode: RepeatMode
        get() = playbackManager.repeatMode

    /** Turn the active [QueueMode] off, or go to the next [RepeatMode] if there is none. */
    fun toggleRepeat() {
        if (mode.value != null) {
            controller.setMode(null)
        } else {
            playbackManager.repeatMode(playbackManager.repeatMode.increment())
        }
    }

    /** Activate a [QueueMode]. */
    fun pick(mode: QueueMode) = controller.setMode(mode)

    /** Change the [RepeatMode], turning the active [QueueMode] off. */
    fun pick(repeatMode: RepeatMode) {
        controller.setMode(null)
        playbackManager.repeatMode(repeatMode)
    }

    /** Whether the queue is shuffled. */
    val isShuffled: Boolean
        get() = playbackManager.isShuffled

    /** Stop playing random songs in between, or toggle shuffle if that is not active. */
    fun toggleShuffle() {
        if (everyOther.value) {
            controller.setEveryOther(false)
        } else {
            playbackManager.shuffled(!playbackManager.isShuffled)
        }
    }

    /** Turn shuffle on or off, and stop playing random songs in between. */
    fun pickShuffle(shuffled: Boolean) {
        if (everyOther.value) {
            controller.setEveryOther(false)
        }
        if (playbackManager.isShuffled != shuffled) {
            playbackManager.shuffled(shuffled)
        }
    }

    /** Play all songs in the library, shuffled. */
    fun shuffleAll() = playbackManager.playDeferred(DeferredPlayback.ShuffleAll)

    /** Play random songs between the songs of the queue. */
    fun pickEveryOther() = controller.setEveryOther(true)
}
