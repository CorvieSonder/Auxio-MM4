/*
 * Copyright (c) 2026 Auxio Project
 * TagFileWriter.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.write

import android.content.Context
import android.net.Uri
import android.widget.Toast
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.R
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.music.MusicSettings
import org.oxycblt.auxio.music.locations.LocationMode
import org.oxycblt.auxio.playback.state.PlaybackStateManager
import org.oxycblt.auxio.playback.state.QueueChange
import org.oxycblt.auxio.util.showToast
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.metadata.TagEdit
import org.oxycblt.musikr.metadata.TagWriter
import timber.log.Timber as L

/** Writes the edits of every [PendingTagSource] into the audio files. */
interface TagFileWriter {
    /**
     * Write every pending edit, if writing to files is turned on and the music comes from chosen
     * folders. The song that is playing right now is written once playback moves on.
     */
    fun flush()
}

@Singleton
class TagFileWriterImpl
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val tagWriteSettings: TagWriteSettings,
    private val musicSettings: MusicSettings,
    private val sources: Lazy<Set<@JvmSuppressWildcards PendingTagSource>>,
    private val musicRepository: MusicRepository,
    private val playbackManager: PlaybackStateManager,
) :
    TagFileWriter,
    TagWriteSettings.Listener,
    MusicRepository.UpdateListener,
    PlaybackStateManager.Listener {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope =
        CoroutineScope(
            SupervisorJob() +
                Dispatchers.IO.limitedParallelism(1) +
                // The databases of the edits can fail too, for example if the storage is full.
                CoroutineExceptionHandler { _, e -> L.e("Unable to write pending edits: $e") },
        )
    private val flushLock = Mutex()
    @Volatile private var heldBack: Music.UID? = null

    /** The dates of files after they were written, as the loaded songs still have the old ones. */
    private val writtenFileMs = mutableMapOf<Uri, Long>()

    init {
        tagWriteSettings.registerListener(this)
        musicRepository.addUpdateListener(this)
        playbackManager.addListener(this)
    }

    override fun flush() {
        // One at a time: another run must not edit a file that this one leaves cut off.
        scope.launch { flushLock.withLock { flushNow() } }
    }

    private suspend fun currentSong() =
        withContext(Dispatchers.Main) { playbackManager.currentSong }

    private suspend fun flushNow() {
        // Also with writing turned off, as the files are damaged either way.
        val current = currentSong()
        val damaged = TagWriter.recover(context, skip = current?.uri)
        heldBack = current?.takeIf { it.uri in damaged }?.uid
        // Files found through the system media database can only be read.
        if (!tagWriteSettings.writeToFiles || musicSettings.locationMode != LocationMode.SAF) {
            return
        }

        val library = musicRepository.library ?: return
        val pendingBySource = sources.get().map { it to it.pending() }
        val edits = mutableMapOf<Music.UID, TagEdit>()
        for ((_, pending) in pendingBySource) {
            for (tag in pending) {
                edits[tag.uid] = edits[tag.uid]?.plus(tag.edit) ?: tag.edit
            }
        }
        if (edits.isEmpty()) {
            return
        }

        var failed = 0
        val unsupportedFormats = sortedSetOf<String>()
        for ((uid, edit) in edits) {
            // Ask again for each file, as playback goes on while this runs.
            if (uid == currentSong()?.uid) {
                L.d("Holding back the write of $uid until playback moves on")
                heldBack = uid
                continue
            }
            val song = library.findSong(uid) ?: continue
            if (song.uri in damaged) {
                L.e("Not writing into ${song.path}, as it is still cut off")
                failed++
                continue
            }
            val fileMs = TagWriter.modifiedMs(context, song.uri)
            if (fileMs != null && fileMs != song.modifiedMs && fileMs != writtenFileMs[song.uri]) {
                // It may hold a newer value, which is only noticed when the file is read again.
                L.w("Not writing into ${song.path}, as it changed since it was loaded")
                continue
            }
            when (val result = TagWriter.write(context, song.uri, edit)) {
                TagWriter.Result.Success -> {
                    L.d("Wrote $edit into ${song.path}")
                    val newFileMs = TagWriter.modifiedMs(context, song.uri)
                    newFileMs?.let { writtenFileMs[song.uri] = it }
                    markWritten(uid, pendingBySource, newFileMs)
                }
                TagWriter.Result.Unsupported -> {
                    L.w("Cannot write tags into ${song.path}, skipping")
                    unsupportedFormats.add(
                        song.path.name.orEmpty().substringAfterLast('.', "?").uppercase(),
                    )
                    markWritten(uid, pendingBySource, fileMs)
                }
                is TagWriter.Result.Failed -> {
                    L.e("Unable to write tags into ${song.path}: ${result.reason}")
                    if (result.originalTouched) {
                        L.e("The original file is cut off until it is recovered: ${song.path}")
                    }
                    failed++
                }
            }
        }

        if (unsupportedFormats.isNotEmpty()) {
            withContext(Dispatchers.Main) {
                val formats = unsupportedFormats.joinToString()
                Toast.makeText(
                        context,
                        context.getString(R.string.err_write_tags_format, formats),
                        Toast.LENGTH_LONG,
                    )
                    .show()
            }
        }
        if (failed > 0) {
            withContext(Dispatchers.Main) { context.showToast(R.string.err_write_tags) }
        }
    }

    private suspend fun markWritten(
        uid: Music.UID,
        pendingBySource: List<Pair<PendingTagSource, List<PendingTag>>>,
        fileMs: Long?,
    ) {
        // Every source has to know the new date, also the ones that had nothing to write.
        for ((source, pending) in pendingBySource) {
            source.onFileWritten(uid, pending.find { it.uid == uid }, fileMs)
        }
    }

    override fun onWriteToFilesChanged() {
        flush()
    }

    override fun onMusicChanges(changes: MusicRepository.Changes) {
        if (changes.deviceLibrary) {
            flush()
        }
    }

    private fun onSongMaybeChanged() {
        val held = heldBack ?: return
        if (playbackManager.currentSong?.uid != held) {
            flush()
        }
    }

    override fun onIndexMoved(index: Int) = onSongMaybeChanged()

    override fun onQueueChanged(
        queue: List<Song>,
        index: Int,
        change: QueueChange,
    ) = onSongMaybeChanged()

    override fun onNewPlayback(
        parent: MusicParent?,
        queue: List<Song>,
        index: Int,
        isShuffled: Boolean,
    ) = onSongMaybeChanged()

    override fun onSessionEnded() = onSongMaybeChanged()
}
