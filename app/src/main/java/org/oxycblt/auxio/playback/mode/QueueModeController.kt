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
import org.oxycblt.auxio.list.adapter.UpdateInstructions
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.playback.state.PlaybackStateManager
import org.oxycblt.auxio.playback.state.QueueChange
import org.oxycblt.auxio.playback.state.RawQueue
import org.oxycblt.auxio.playback.state.RepeatMode
import org.oxycblt.auxio.util.Event
import org.oxycblt.auxio.util.MutableEvent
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

    /** Something to tell the user about the modes. */
    val message: Event<QueueModeMessage>

    /** Whether [undoClear] can bring the last queue back. */
    val canUndoClear: StateFlow<Boolean>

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

    /**
     * Turn shuffle on or off. Stops playing random songs in between, as only one of them can be
     * active.
     *
     * @param shuffled Whether to shuffle the queue.
     */
    fun setShuffled(shuffled: Boolean)

    /** Stop playing random songs in between, or toggle shuffle if that is not active. */
    fun toggleShuffle()

    /**
     * Remove every song but the current one from the queue. Also turns off the modes that add
     * songs, as they would fill the queue again.
     */
    fun clearQueue()

    /** Bring back the queue and the modes from before [clearQueue]. */
    fun undoClear()

    /** Drop the queue that is kept for [undoClear]. */
    fun forgetCleared()

    /**
     * Called by the player when something new is about to play, but not when the last queue is
     * restored. Turns everything off, as the modes are meant for the queue they were picked in.
     */
    fun onNewSelection()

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
    // Whether random songs may be missing between the next songs. Not set when the user edits the
    // queue, as they could not remove or replace the random songs otherwise.
    private var interleaveDue = false
    // Whether the mode changed, so that the songs it added have to be replaced.
    private var restartDue = false
    // Whether the user just asked for random songs in between, and should know if there are none.
    private var betweenPicked = false
    // Whether the queue is being changed by this class.
    private var applying = false
    // What the last clear removed. Dropped once the queue or the modes change again.
    private var cleared: ClearedQueue? = null
        set(value) {
            field = value
            canUndoClear.value = value != null
        }

    override val mode: StateFlow<QueueMode?>
        field = MutableStateFlow(store.mode)

    override val everyOther: StateFlow<Boolean>
        field = MutableStateFlow(store.everyOther)

    override val added: StateFlow<AddedSongs>
        field = MutableStateFlow(store.added)

    override val message: Event<QueueModeMessage>
        field = MutableEvent<QueueModeMessage>()

    override val canUndoClear: StateFlow<Boolean>
        field = MutableStateFlow(false)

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
        forgetCleared()
        if (mode != null && playbackManager.repeatMode != RepeatMode.NONE) {
            playbackManager.repeatMode(RepeatMode.NONE)
        }
        if (this.mode.value != mode) {
            restartDue = true
            interleaveDue = true
        }
        this.mode.value = mode
        store.mode = mode
        listener?.onQueueModeChanged()
        update()
    }

    override fun setEveryOther(enabled: Boolean) {
        L.d("Changing every-other shuffle to $enabled [removeWhenOff=${store.removeWhenOff}]")
        forgetCleared()
        job?.cancel()
        everyOther.value = enabled
        store.everyOther = enabled
        interleaveDue = enabled
        betweenPicked = enabled
        if (!enabled && store.removeWhenOff) {
            removeBetween()
        }
        update()
    }

    override fun setShuffled(shuffled: Boolean) {
        // The random songs have to be gone before the queue is reordered, as some of them could end
        // up before the current song otherwise.
        if (everyOther.value) {
            setEveryOther(false)
        }
        if (playbackManager.isShuffled != shuffled) {
            playbackManager.shuffled(shuffled)
        }
    }

    override fun toggleShuffle() {
        if (everyOther.value) {
            setEveryOther(false)
        } else {
            playbackManager.shuffled(!playbackManager.isShuffled)
        }
    }

    override fun clearQueue() {
        val mode = mode.value
        val everyOther = everyOther.value
        val added = added.value
        job?.cancel()
        // Changed directly, as the usual way would remove the added songs one by one first.
        changeModes(mode.takeIf { it == QueueMode.END_AFTER_SONG }, false)
        restartDue = false
        val rawQueue = playbackManager.clearQueue()
        // Set last, as the change to the queue drops what was cleared before.
        cleared = rawQueue?.let { ClearedQueue(it, mode, everyOther, added) }
    }

    override fun undoClear() {
        val cleared = cleared ?: return
        L.d("Undoing queue clear")
        // Mark the songs first, so that the queue already shows them as added.
        changeAdded(cleared.added)
        playbackManager.restoreQueue(cleared.rawQueue)
        changeModes(cleared.mode, cleared.everyOther)
        // The random songs are already back in place.
        interleaveDue = false
        forgetCleared()
    }

    override fun forgetCleared() {
        cleared = null
    }

    override fun onNewSelection() {
        forgetCleared()
        job?.cancel()
        if (mode.value != null || everyOther.value) {
            message.put(QueueModeMessage.RESET)
        }
        mode.value = null
        store.mode = null
        everyOther.value = false
        store.everyOther = false
        restartDue = false
        changeAdded(AddedSongs())
        listener?.onQueueModeChanged()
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
        forgetCleared()
        if (applying) return
        val instructions = change.instructions
        if (instructions is UpdateInstructions.Add) {
            // Songs that the user queues are theirs, even if a mode added them before.
            val end = (instructions.at + instructions.size).coerceAtMost(queue.size)
            val queued = (instructions.at until end).mapTo(mutableSetOf()) { queue[it].uid }
            changeAdded(added.value.withQueued(queued))
        }
        if (change.type == QueueChange.Type.SONG) {
            interleaveDue = true
        }
        trackQueue(queue)
        update()
    }

    override fun onQueueReordered(queue: List<Song>, index: Int, isShuffled: Boolean) {
        forgetCleared()
        trackQueue(queue)
        update()
    }

    override fun onNewPlayback(
        parent: MusicParent?,
        queue: List<Song>,
        index: Int,
        isShuffled: Boolean,
    ) {
        forgetCleared()
        trackQueue(queue)
        interleaveDue = true
        update()
    }

    // --- INTERNAL FUNCTIONS ---

    /** Check if the songs after the current one have to change, and change them if so. */
    private fun update() {
        job?.cancel()
        val queue = playbackManager.queue
        val index = playbackManager.index
        if (index !in queue.indices) return
        val extendMode = mode.value?.takeIf { it != QueueMode.END_AFTER_SONG }
        val interleave = everyOther.value && interleaveDue
        if (extendMode == null && !interleave && !restartDue) return

        // Any change to the queue or the modes cancels this job, so the plan cannot be outdated by
        // the time that it is applied.
        job = scope.launch {
            val library = musicRepository.library ?: return@launch
            val restart = restartDue
            val planner = QueuePlanner(library.songs, queue, index, added.value)
            val plan =
                withContext(Dispatchers.Default) {
                    planner.plan(extendMode, interleave, restart)
                }
            interleaveDue = false
            restartDue = false
            report(plan)
            if (plan.isEmpty()) return@launch
            L.d("Changing queue [removed=${plan.remove.size} inserted=${plan.insert.size}]")
            // Mark the songs first, so that the queue already shows them as added.
            changeAdded(plan.added)
            edit(plan.remove, plan.insert)
        }
    }

    /** Change the modes without changing the queue. */
    private fun changeModes(mode: QueueMode?, everyOther: Boolean) {
        this.mode.value = mode
        store.mode = mode
        this.everyOther.value = everyOther
        store.everyOther = everyOther
        listener?.onQueueModeChanged()
    }

    /** Remove the random songs that are still to come. */
    private fun removeBetween() {
        val queue = playbackManager.queue
        val upcoming = playbackManager.index + 1..queue.lastIndex
        val remove = upcoming.filterTo(mutableSetOf()) { queue[it].uid in added.value.interleaved }
        if (remove.isEmpty()) return
        L.d("Removing random songs [removed=${remove.size}]")
        val removed = remove.mapTo(mutableSetOf()) { queue[it].uid }
        changeAdded(added.value.filter { it !in removed })
        edit(remove, emptyMap())
    }

    /** Change the queue without handling it as a change by the user. */
    private fun edit(remove: Set<Int>, insert: Map<Int, List<Song>>) {
        applying = true
        playbackManager.editUpcoming(remove, insert)
        applying = false
    }

    /** Tell the user if a mode has no songs left to add, and turn it off. */
    private fun report(plan: QueuePlan) {
        if (plan.extendMessage != null) {
            // Not done with setMode, as that would remove the songs that were added before.
            mode.value = null
            store.mode = null
            message.put(plan.extendMessage)
        }
        if (plan.betweenMessage != null && betweenPicked) {
            everyOther.value = false
            store.everyOther = false
            message.put(plan.betweenMessage)
        }
        betweenPicked = false
    }

    /** Forget added songs that are not in the queue anymore. */
    private fun trackQueue(queue: List<Song>) {
        val current = added.value
        if (current.isEmpty()) return
        val uids = queue.mapTo(mutableSetOf()) { it.uid }
        changeAdded(current.filter { it in uids })
    }

    private fun changeAdded(new: AddedSongs) {
        if (added.value == new) return
        added.value = new
        store.added = new
    }

    /** The queue and the modes from before the queue was cleared. */
    private class ClearedQueue(
        val rawQueue: RawQueue,
        val mode: QueueMode?,
        val everyOther: Boolean,
        val added: AddedSongs,
    )
}
