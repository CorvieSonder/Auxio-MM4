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
import org.oxycblt.auxio.playback.state.PlaybackStateManager
import org.oxycblt.auxio.playback.state.RepeatMode
import org.oxycblt.auxio.util.Event
import org.oxycblt.musikr.Artist
import org.oxycblt.musikr.Song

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

    /** Whether the queue is shuffled with similar songs spread out. */
    val spaced: StateFlow<Boolean> = controller.spaced

    /** The songs that were added to the current queue. */
    val added: StateFlow<AddedSongs> = controller.added

    /** Something to tell the user about the modes. */
    val message: Event<QueueModeMessage> = controller.message

    /** What [undo] would take back, or null if there is nothing. */
    val undoable: StateFlow<QueueUndo?> = controller.undoable

    /** The current [RepeatMode]. */
    val repeatMode: RepeatMode
        get() = playbackManager.repeatMode

    /** Turn the active [QueueMode] off, or go to the next [RepeatMode] if there is none. */
    fun toggleRepeat() {
        if (mode.value?.replaces == false) {
            controller.setMode(null)
        } else {
            playbackManager.repeatMode(playbackManager.repeatMode.increment())
        }
    }

    /** Activate a [QueueMode]. */
    fun pick(mode: QueueMode) = controller.setMode(mode)

    /** Change the [RepeatMode], turning the active [QueueMode] off unless it replaces songs. */
    fun pick(repeatMode: RepeatMode) {
        if (mode.value?.replaces == false) {
            controller.setMode(null)
        }
        playbackManager.repeatMode(repeatMode)
    }

    /** Whether the queue is shuffled. */
    val isShuffled: Boolean
        get() = playbackManager.isShuffled

    /** Turn off the active kind of shuffle, or toggle shuffle if there is none. */
    fun toggleShuffle() = controller.toggleShuffle()

    /** Turn shuffle on or off, and stop playing random songs in between. */
    fun pickShuffle(shuffled: Boolean) = controller.setShuffled(shuffled)

    /** Play random songs between the songs of the queue. */
    fun pickEveryOther() = controller.setEveryOther(true)

    /** Shuffle the queue with similar songs spread out. */
    fun pickSpaced() = controller.shuffleSpaced()

    /** Remove every song but the current one from the queue, and turn off modes that add songs. */
    fun clearQueue() = controller.clearQueue()

    /** Bring back the queue from before it was cleared or replaced. */
    fun undo() = controller.undo()

    /** Drop the queue that is kept for [undo]. */
    fun forgetUndo() = controller.forgetUndo()

    /** Replace the songs still to come with a mix of songs that share a genre with a [Song]. */
    fun mixGenresOf(song: Song) = controller.mixGenres(song.genres, song)

    /** Replace the songs still to come with a mix of songs in the genres of an [Artist]. */
    fun mixGenresOf(artist: Artist) = controller.mixGenres(artist.genres)
}
