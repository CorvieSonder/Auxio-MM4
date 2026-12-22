/*
 * Copyright (c) 2026 Auxio Project
 * QueueModeController.kt is part of Auxio.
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

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.playback.state.PlaybackStateManager
import org.oxycblt.auxio.playback.state.QueueChange
import org.oxycblt.auxio.playback.state.RepeatMode
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Song
import timber.log.Timber as L

/** Adds songs to the queue as it plays, or stops it early, depending on the [QueueMode]. */
interface QueueModeController {
    /** The active [QueueMode], or null if there is none. */
    val mode: StateFlow<QueueMode?>

    /** Whether a random song is played between the songs of the queue. */
    val everyOther: StateFlow<Boolean>

    /** The songs that were added to the current queue. */
    val added: StateFlow<AddedSongs>

    /** Whether the player should pause at the end of the current song. */
    val pauseAtSongEnd: Boolean

    /**
     * Change the active [QueueMode]. Turns repeating off if there is one.
     *
     * @param mode The new [QueueMode], or null for none.
     */
    fun setMode(mode: QueueMode?)

    /**
     * Change whether a random song is played between the songs of the queue.
     *
     * @param enabled Whether to play random songs in between.
     */
    fun setEveryOther(enabled: Boolean)

    /** Called by the player when it has paused at the end of a song. */
    fun onPausedAtSongEnd()

    /**
     * Set the [Listener] that applies the mode to the player.
     *
     * @param listener The [Listener], or null to remove the current one.
     */
    fun setListener(listener: Listener?)

    /** Applies the mode to the player. */
    interface Listener {
        /** Called when [pauseAtSongEnd] may have changed. */
        fun onQueueModeChanged()
    }
}

@Singleton
class QueueModeControllerImpl
@Inject
constructor(
    private val playbackManager: PlaybackStateManager,
    private val musicRepository: MusicRepository,
    private val store: QueueModeStore,
) : QueueModeController, PlaybackStateManager.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var listener: QueueModeController.Listener? = null
    // Whether the current song still needs a check for a random song after it. Not set when the
    // user edits the queue, as they could not remove or replace the random song otherwise.
    private var interleaveDue = false
    private var extendingLast = false

    override val mode: StateFlow<QueueMode?>
        field = MutableStateFlow(store.mode)

    override val everyOther: StateFlow<Boolean>
        field = MutableStateFlow(store.everyOther)

    override val added: StateFlow<AddedSongs>
        field = MutableStateFlow(store.added)

    override val pauseAtSongEnd: Boolean
        get() = mode.value == QueueMode.END_AFTER_SONG

    init {
        playbackManager.addListener(this)
    }

    override fun setListener(listener: QueueModeController.Listener?) {
        this.listener = listener
        listener?.onQueueModeChanged()
    }

    override fun setMode(mode: QueueMode?) {
        L.d("Changing queue mode to $mode")
        if (mode != null && playbackManager.repeatMode != RepeatMode.NONE) {
            playbackManager.repeatMode(RepeatMode.NONE)
        }
        this.mode.value = mode
        store.mode = mode
        listener?.onQueueModeChanged()
        update()
    }

    override fun setEveryOther(enabled: Boolean) {
        L.d("Changing every-other shuffle to $enabled")
        everyOther.value = enabled
        store.everyOther = enabled
        interleaveDue = enabled
        update()
    }

    override fun onPausedAtSongEnd() {
        if (pauseAtSongEnd) {
            L.d("Song ended, turning queue mode off")
            setMode(null)
        }
    }

    // --- PLAYBACKSTATEMANAGER CALLBACKS ---

    override fun onRepeatModeChanged(repeatMode: RepeatMode) {
        if (repeatMode != RepeatMode.NONE && mode.value != null) {
            setMode(null)
        }
    }

    override fun onIndexMoved(index: Int) {
        interleaveDue = true
        update()
    }

    override fun onQueueChanged(queue: List<Song>, index: Int, change: QueueChange) {
        if (change.type == QueueChange.Type.SONG || extendingLast) {
            interleaveDue = true
        }
        trackQueue(queue)
        update()
    }

    override fun onQueueReordered(queue: List<Song>, index: Int, isShuffled: Boolean) {
        interleaveDue = true
        trackQueue(queue)
        update()
    }

    override fun onNewPlayback(
        parent: MusicParent?,
        queue: List<Song>,
        index: Int,
        isShuffled: Boolean,
    ) {
        // This is also called when the last queue is restored, in which case the added songs are
        // still in it.
        if (!added.value.isEmpty() && added.value.queueId != queue.identify()) {
            changeAdded(AddedSongs())
        }
        interleaveDue = true
        update()
    }

    // --- INTERNAL FUNCTIONS ---

    /** Check if the queue needs more songs, and add them if so. */
    private fun update() {
        job?.cancel()
        val queue = playbackManager.queue
        val index = playbackManager.index
        val current = queue.getOrNull(index) ?: return
        val interleaved = added.value.interleaved

        val extendMode =
            mode.value?.takeIf {
                it != QueueMode.END_AFTER_SONG && queue.lastIndex - index <= MIN_LEFT
            }
        val next = queue.getOrNull(index + 1)
        val interleave =
            everyOther.value &&
                interleaveDue &&
                next != null &&
                current.uid !in interleaved &&
                next.uid !in interleaved
        if (!interleave) {
            interleaveDue = false
        }
        if (extendMode == null && !interleave) return

        // Any change to the queue or the modes cancels this job, so nothing here can be outdated
        // by the time that the songs are added.
        job = scope.launch {
            val library = musicRepository.library ?: return@launch
            val (extension, between) =
                withContext(Dispatchers.Default) {
                    val exclude = queue.mapTo(mutableSetOf()) { it.uid }
                    val extension =
                        extendMode
                            ?.let {
                                library.songs.pickSimilar(it, seed(queue, index), exclude, BATCH)
                            }
                            .orEmpty()
                    extension.mapTo(exclude) { it.uid }
                    val between =
                        if (interleave) library.songs.pickRandom(exclude, 1) else emptyList()
                    extension to between
                }
            interleaveDue = false
            L.d("Adding ${between.size} songs in between and ${extension.size} at the end")
            // Songs are marked right before they are added, so that the queue already shows them
            // as added. Marks of songs that are not in the queue yet are lost when it changes.
            if (between.isNotEmpty()) {
                val marks = added.value
                changeAdded(marks.copy(interleaved = marks.interleaved + between.map { it.uid }))
                playbackManager.playNext(between)
            }
            if (extension.isNotEmpty()) {
                val marks = added.value
                changeAdded(marks.copy(extended = marks.extended + extension.map { it.uid }))
                // The last song had nothing after it to play a random song before, but now does.
                extendingLast = next == null
                playbackManager.addToQueue(extension)
                extendingLast = false
            }
        }
    }

    /**
     * Get the song that decides what the queue is extended with. This is the last one that was not
     * added, so that the added songs do not drift away from what the user picked.
     */
    private fun seed(queue: List<Song>, index: Int): Song {
        val added = added.value
        return (index downTo 0).firstOrNull { queue[it].uid !in added }?.let { queue[it] }
            ?: queue[index]
    }

    /** Keep the added songs in line with the queue after it was edited. */
    private fun trackQueue(queue: List<Song>) {
        val current = added.value
        if (current.isEmpty()) return
        val uids = queue.mapTo(mutableSetOf()) { it.uid }
        changeAdded(
            AddedSongs(
                extended = current.extended.intersect(uids),
                interleaved = current.interleaved.intersect(uids),
                queueId = queue.identify(),
            ),
        )
    }

    private fun changeAdded(new: AddedSongs) {
        if (added.value == new) return
        added.value = new
        store.added = new
    }

    /** A cheap way to tell a restored queue from a new one, which would not have added songs. */
    private fun List<Song>.identify() = "$size ${firstOrNull()?.uid} ${lastOrNull()?.uid}"

    private companion object {
        /** Extend the queue once there are this many songs or fewer after the current one. */
        const val MIN_LEFT = 5
        /** How many songs to extend the queue with at once. */
        const val BATCH = 10
    }
}
