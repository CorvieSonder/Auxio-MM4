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
import org.oxycblt.auxio.playback.state.PlaybackCommand
import org.oxycblt.auxio.playback.state.PlaybackStateManager
import org.oxycblt.auxio.playback.state.QueueChange
import org.oxycblt.auxio.playback.state.RawQueue
import org.oxycblt.auxio.playback.state.RepeatMode
import org.oxycblt.auxio.playback.state.ShuffleMode
import org.oxycblt.auxio.util.Event
import org.oxycblt.auxio.util.MutableEvent
import org.oxycblt.musikr.Genre
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Song
import timber.log.Timber as L

/** Adds songs to the queue as it plays, or stops it early, depending on the [QueueMode]. */
interface QueueModeController {
    /** The active [QueueMode], or null if there is none. */
    val mode: StateFlow<QueueMode?>

    /** Whether a random song is played between the songs of the queue. */
    val everyOther: StateFlow<Boolean>

    /**
     * Whether the queue is shuffled with similar songs spread out. Stays on below modes that are
     * shown instead of it, like shuffle does.
     */
    val spaced: StateFlow<Boolean>

    /** The songs that were added to the current queue. */
    val added: StateFlow<AddedSongs>

    /** Something to tell the user about the modes. */
    val message: Event<QueueModeMessage>

    /** What [undo] would take back, or null if there is nothing. */
    val undoable: StateFlow<QueueUndo?>

    /** Whether the player should pause at the end of the current song. */
    val pauseAtSongEnd: Boolean

    /**
     * Change the active [QueueMode]. Turns repeating off if there is one, unless it replaces songs.
     * If the mode replaces the songs still to come but finds none for the current song, nothing
     * changes.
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
     * Turn shuffle on or off. Stops playing random songs in between and modes that replace songs,
     * as only one kind of shuffle can be active.
     *
     * @param shuffled Whether to shuffle the queue.
     */
    fun setShuffled(shuffled: Boolean)

    /**
     * Shuffle the songs of the queue with the ones of the same artist or album spread out, until
     * the queue is shuffled in another way or something new is played. Stops the other kinds of
     * shuffle.
     */
    fun shuffleSpaced()

    /** Turn off the active kind of shuffle, or toggle shuffle if there is none. */
    fun toggleShuffle()

    /**
     * Remove every song but the current one from the queue. Also turns off the modes that add
     * songs, as they would fill the queue again.
     */
    fun clearQueue()

    /**
     * Replace the songs still to come with a random mix of songs in the given genres, and turn off
     * the active modes. Keeps the songs that the user queued. Plays the mix if nothing is playing.
     *
     * @param genres The genres to mix.
     * @param first The song to start with if nothing is playing, or null for a random one.
     */
    fun mixGenres(genres: List<Genre>, first: Song? = null)

    /** Bring back the queue and the modes from before the queue was cleared or replaced. */
    fun undo()

    /** Drop the queue that is kept for [undo]. */
    fun forgetUndo()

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
    private val commandFactory: PlaybackCommand.Factory,
    private val musicRepository: MusicRepository,
    private val store: QueueModeStore,
    private val replacedStore: ReplacedQueueStore,
) : QueueModeController, PlaybackStateManager.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    // Looks for songs to replace the ones still to come with.
    private var replaceJob: Job? = null
    // The song that a mode that replaces songs goes by.
    private var seed = store.seed
    // The queue from before a mode replaced its songs, to bring them back once it is turned off.
    private var replaced: ReplacedQueue? = null
    // Reads the queue above after the app restarts.
    private var loadJob: Job? = null
    // Stores the queue above.
    private var saveJob: Job? = null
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
    // The queue before it was cleared or replaced. Dropped once the song, the queue or the modes
    // change again.
    private var last: LastQueue? = null
        set(value) {
            field = value
            undoable.value = value?.undo
        }

    override val mode: StateFlow<QueueMode?>
        field = MutableStateFlow(store.mode)

    override val everyOther: StateFlow<Boolean>
        field = MutableStateFlow(store.everyOther)

    override val spaced: StateFlow<Boolean>
        field = MutableStateFlow(store.spaced)

    override val added: StateFlow<AddedSongs>
        field = MutableStateFlow(store.added)

    override val message: Event<QueueModeMessage>
        field = MutableEvent<QueueModeMessage>()

    override val undoable: StateFlow<QueueUndo?>
        field = MutableStateFlow<QueueUndo?>(null)

    override val pauseAtSongEnd: Boolean
        get() = mode.value == QueueMode.END_AFTER_SONG

    init {
        playbackManager.addListener(this)
        if (store.mode?.replaces == true) {
            loadJob = scope.launch { replaced = replacedStore.read() }
        }
    }

    override fun setListener(listener: QueueModeController.Listener?) {
        this.listener = listener
        listener?.onQueueModeChanged()
    }

    override fun setMode(mode: QueueMode?) {
        L.d("Changing queue mode to $mode")
        replaceJob?.cancel()
        if (mode != null && mode.replaces) {
            startReplacing(mode)
            return
        }
        forgetUndo()
        if (mode != null && playbackManager.repeatMode != RepeatMode.NONE) {
            playbackManager.repeatMode(RepeatMode.NONE)
        }
        val old = this.mode.value
        if (old != mode) {
            if (old?.replaces == true) {
                restoreReplaced()
            }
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
        forgetUndo()
        job?.cancel()
        replaceJob?.cancel()
        if (enabled && mode.value?.replaces == true) {
            stopReplacing()
        }
        everyOther.value = enabled
        store.everyOther = enabled
        interleaveDue = enabled
        betweenPicked = enabled
        if (!enabled && store.removeWhenOff) {
            removeUpcoming(added.value.interleaved)
        }
        update()
    }

    override fun setShuffled(shuffled: Boolean) {
        // The random songs have to be gone before the queue is reordered, as some of them could end
        // up before the current song otherwise.
        if (everyOther.value) {
            setEveryOther(false)
        }
        stopReplacing()
        if (playbackManager.isShuffled != shuffled || spaced.value) {
            playbackManager.shuffled(shuffled)
        }
    }

    override fun shuffleSpaced() {
        if (everyOther.value) {
            setEveryOther(false)
        }
        stopReplacing()
        val rawQueue = playbackManager.rawQueue
        if (rawQueue.heapIndex !in rawQueue.heap.indices) return
        L.d("Spreading out ${rawQueue.heap.size} songs")
        forgetUndo()
        applying = true
        playbackManager.shuffled(rawQueue.heap.spacedOrder(rawQueue.heapIndex))
        applying = false
        changeSpaced(true)
        update()
    }

    override fun toggleShuffle() {
        if (everyOther.value) {
            setEveryOther(false)
        } else if (mode.value?.replaces == true) {
            stopReplacing()
        } else {
            playbackManager.shuffled(!playbackManager.isShuffled)
        }
    }

    override fun clearQueue() {
        val mode = mode.value
        val everyOther = everyOther.value
        val spaced = spaced.value
        val added = added.value
        job?.cancel()
        replaceJob?.cancel()
        // Changed directly, as the usual way would remove the added songs one by one first.
        changeModes(mode.takeIf { it == QueueMode.END_AFTER_SONG }, false)
        restartDue = false
        val replaced = replaced
        changeReplaced(null)
        val rawQueue = playbackManager.clearQueue()
        // Set last, as the change to the queue drops what was cleared before.
        last = rawQueue?.let {
            LastQueue(QueueUndo.CLEARED, it, mode, everyOther, spaced, added, seed, replaced)
        }
    }

    override fun mixGenres(genres: List<Genre>, first: Song?) {
        L.d("Mixing ${genres.size} genres")
        replaceJob?.cancel()
        replaceJob = scope.launch {
            val library = musicRepository.library ?: return@launch
            val songs = withContext(Dispatchers.Default) { library.songs.pickByGenres(genres) }
            if (songs.isEmpty()) {
                message.put(QueueModeMessage.NO_GENRE)
                return@launch
            }
            if (playbackManager.currentSong == null) {
                val mix = (listOfNotNull(first) + songs.filter { it.uid != first?.uid })
                commandFactory
                    .songs(mix.take(MIX_SIZE), ShuffleMode.OFF)
                    ?.let(playbackManager::play)
                return@launch
            }
            val replaced =
                replaceUpcoming(songs, MIX_SIZE, null) { added, mix ->
                    added.copy(mixed = added.mixed + mix)
                }
            if (!replaced) {
                message.put(QueueModeMessage.NO_SAME_GENRE)
            }
        }
    }

    override fun undo() {
        val last = last ?: return
        L.d("Undoing ${last.undo}")
        job?.cancel()
        replaceJob?.cancel()
        // The modes must not add songs while the queue is being put back.
        changeModes(null, false)
        // Mark the songs first, so that the queue already shows them as added.
        changeAdded(last.added)
        replaceQueue(last.rawQueue)
        changeModes(last.mode, last.everyOther)
        changeSpaced(last.spaced)
        // The added songs are already back in place.
        interleaveDue = false
        restartDue = false
        changeSeed(last.seed)
        changeReplaced(last.replaced)
        forgetUndo()
    }

    override fun forgetUndo() {
        last = null
    }

    override fun onNewSelection() {
        forgetUndo()
        job?.cancel()
        replaceJob?.cancel()
        if (mode.value != null || everyOther.value || spaced.value) {
            message.put(QueueModeMessage.RESET)
        }
        mode.value = null
        store.mode = null
        everyOther.value = false
        store.everyOther = false
        changeSpaced(false)
        restartDue = false
        changeReplaced(null)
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
        if (repeatMode != RepeatMode.NONE && mode.value?.replaces == false) {
            setMode(null)
        }
    }

    override fun onIndexMoved(index: Int) {
        // The old queue can only be put back around the song that it was replaced at.
        forgetUndo()
        interleaveDue = true
        update()
    }

    override fun onQueueChanged(queue: List<Song>, index: Int, change: QueueChange) {
        forgetUndo()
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
        forgetUndo()
        if (applying) return
        changeSpaced(false)
        trackQueue(queue)
        update()
    }

    override fun onNewPlayback(
        parent: MusicParent?,
        queue: List<Song>,
        index: Int,
        isShuffled: Boolean,
    ) {
        forgetUndo()
        if (!isShuffled) {
            changeSpaced(false)
        }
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
            val seed = seed?.let(library::findSong)
            val planner =
                QueuePlanner(library.songs, queue, index, added.value, seed, store.decadeExcluded)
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

    /**
     * Activate a mode that replaces the songs still to come, if it finds any for the current one.
     */
    private fun startReplacing(mode: QueueMode) {
        val song = playbackManager.currentSong ?: return
        if (this.mode.value == mode) return
        if (!mode.fits(song)) {
            message.put(
                if (mode == QueueMode.DECADE_SHUFFLE) QueueModeMessage.NO_YEAR
                else QueueModeMessage.NO_MOOD,
            )
            return
        }
        val excluded = store.decadeExcluded
        replaceJob = scope.launch {
            val library = musicRepository.library ?: return@launch
            val songs =
                withContext(Dispatchers.Default) {
                    library.songs.pickSimilar(mode, song, emptySet(), Int.MAX_VALUE, excluded)
                }
            val oldSeed = seed
            changeSeed(song.uid)
            val replaced =
                replaceUpcoming(songs, QueuePlanner.BATCH, mode, oldSeed) { added, new ->
                    added.copy(extended = added.extended + new)
                }
            if (!replaced) {
                changeSeed(oldSeed)
                message.put(
                    if (mode == QueueMode.DECADE_SHUFFLE) QueueModeMessage.NO_SAME_DECADE
                    else QueueModeMessage.NO_SAME_MOOD,
                )
            }
        }
    }

    /**
     * Replace the songs still to come, except for the ones that the user queued.
     *
     * @param songs The songs to choose from.
     * @param count How many songs to add at most.
     * @param mode The [QueueMode] to activate, in place of the active modes.
     * @param oldSeed The song that the active [QueueMode] goes by.
     * @param mark Marks the UIDs of the new songs as added.
     * @return Whether there were any songs to add. Nothing changes otherwise.
     */
    private fun replaceUpcoming(
        songs: List<Song>,
        count: Int,
        mode: QueueMode?,
        oldSeed: Music.UID? = seed,
        mark: (AddedSongs, Set<Music.UID>) -> AddedSongs,
    ): Boolean {
        val rawQueue = playbackManager.rawQueue
        val oldAdded = added.value
        val kept = rawQueue.replaceUpcoming(emptyList()) { it.uid in oldAdded.queued }
        val keptUids = kept.heap.mapTo(mutableSetOf()) { it.uid }
        val new = songs.asSequence().filter { it.uid !in keptUids }.take(count).toList()
        if (new.isEmpty()) return false
        L.d("Replacing upcoming songs [mode=$mode kept=${keptUids.size} new=${new.size}]")
        val before =
            LastQueue(
                QueueUndo.REPLACED,
                rawQueue,
                this.mode.value,
                everyOther.value,
                spaced.value,
                oldAdded,
                oldSeed,
                replaced,
            )
        job?.cancel()
        changeReplaced(
            when {
                mode == null -> null
                // Songs of another mode do not have to come back.
                this.mode.value?.replaces == true && replaced != null -> replaced
                else -> ReplacedQueue.from(rawQueue, oldAdded)
            },
        )
        changeModes(mode, false)
        if (mode == null) {
            // The new songs stay, and they are not spread out.
            changeSpaced(false)
        }
        interleaveDue = false
        restartDue = false
        val newUids = new.mapTo(mutableSetOf()) { it.uid }
        // Mark the songs first, so that the queue already shows them as added.
        changeAdded(mark(oldAdded.filter { it in keptUids }, newUids))
        replaceQueue(kept.replaceUpcoming(new) { true })
        // Set last, as the change to the queue drops what was kept before.
        last = before
        return true
    }

    /** Change the modes without changing the queue. */
    private fun changeModes(mode: QueueMode?, everyOther: Boolean) {
        this.mode.value = mode
        store.mode = mode
        this.everyOther.value = everyOther
        store.everyOther = everyOther
        listener?.onQueueModeChanged()
    }

    /** Turn off a mode that replaces songs, and bring back the songs that it replaced. */
    private fun stopReplacing() {
        if (mode.value?.replaces != true) return
        setMode(null)
    }

    /**
     * Bring back the songs that a mode replaced, except for the ones that were played since.
     *
     * @param keepAdded Whether to keep the songs of the mode that are still to come.
     */
    private fun restoreReplaced(keepAdded: Boolean = false) {
        val old = replaced
        val library = musicRepository.library
        changeReplaced(null)
        if (old == null || library == null) {
            if (!keepAdded) removeUpcoming(added.value.extended)
            return
        }
        val current = added.value
        val kept =
            playbackManager.rawQueue.replaceUpcoming(emptyList()) {
                keepAdded || it.uid !in current.extended
            }
        val keptUids = kept.heap.mapTo(mutableSetOf()) { it.uid }
        val songs =
            old.upcoming
                .map { old.order[it] }
                .filter { it !in keptUids }
                // The library may have been reloaded since.
                .mapNotNull { library.findSong(it) }
        L.d("Bringing back replaced songs [kept=${keptUids.size} old=${songs.size}]")
        val oldMixed = songs.map { it.uid }.filter { it in old.mixed }
        val marks = current.filter { it in keptUids }
        // Mark the songs first, so that the queue already shows them as added.
        changeAdded(marks.copy(mixed = marks.mixed + oldMixed))
        replaceQueue(kept.append(songs, old.order))
    }

    /** Remove the songs with the given UIDs that are still to come. */
    private fun removeUpcoming(uids: Set<Music.UID>) {
        val queue = playbackManager.queue
        val upcoming = playbackManager.index + 1..queue.lastIndex
        val remove = upcoming.filterTo(mutableSetOf()) { queue[it].uid in uids }
        if (remove.isEmpty()) return
        L.d("Removing added songs [removed=${remove.size}]")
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

    /** Put another queue around the current song without handling it as a change by the user. */
    private fun replaceQueue(rawQueue: RawQueue) {
        applying = true
        playbackManager.replaceQueue(rawQueue)
        applying = false
    }

    /** Tell the user if a mode has no songs left to add, and turn it off. */
    private fun report(plan: QueuePlan) {
        if (plan.extendMessage != null) {
            if (mode.value?.replaces == true) {
                restoreReplaced(keepAdded = true)
            }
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

    private fun changeSpaced(new: Boolean) {
        if (spaced.value == new) return
        spaced.value = new
        store.spaced = new
    }

    private fun changeReplaced(new: ReplacedQueue?) {
        loadJob?.cancel()
        if (replaced == new) return
        replaced = new
        val previous = saveJob
        saveJob = scope.launch {
            // The last change has to be stored last.
            previous?.join()
            replacedStore.write(new)
        }
    }

    private fun changeSeed(new: Music.UID?) {
        seed = new
        store.seed = new
    }

    private fun changeAdded(new: AddedSongs) {
        if (added.value == new) return
        added.value = new
        store.added = new
    }

    /** The queue and the modes from before the queue was cleared or replaced. */
    private class LastQueue(
        val undo: QueueUndo,
        val rawQueue: RawQueue,
        val mode: QueueMode?,
        val everyOther: Boolean,
        val spaced: Boolean,
        val added: AddedSongs,
        val seed: Music.UID?,
        val replaced: ReplacedQueue?,
    )

    private companion object {
        /** How many songs a genre mix has. */
        const val MIX_SIZE = 50
    }
}
