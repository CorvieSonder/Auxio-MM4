/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistFolderViewModel.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.tree

import android.net.Uri
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.util.AppScope
import org.oxycblt.auxio.util.Event
import org.oxycblt.auxio.util.MutableEvent
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.playlist.ExportConfig
import timber.log.Timber as L

/** Drives exporting and importing playlists as nested folders of M3U8 files. */
@HiltViewModel
class PlaylistFolderViewModel
@Inject
constructor(
    private val musicRepository: MusicRepository,
    private val playlistTreeRepository: PlaylistTreeRepository,
    private val exporter: PlaylistFolderExporter,
    private val importer: PlaylistFolderImporter,
    private val sync: PlaylistFolderSync,
    private val changesExporter: PlaylistChangesExporter,
) : ViewModel() {
    /** A request to pick a folder to import, awaiting a view that can show the folder picker. */
    val importRequest: Event<ImportRequest>
        field = MutableEvent<ImportRequest>()

    /** What an import or sync has to know from the user, or null if nothing is open. */
    val question: StateFlow<FolderQuestion?>
        field = MutableStateFlow<FolderQuestion?>(null)

    /** The outcome of the last export or import, awaiting a view that can show it. */
    val message: Event<FolderMessage>
        field = MutableEvent<FolderMessage>()

    /** The folder import waiting for the folder picker to return. */
    var pendingImport: ImportRequest? = null

    /** Whether [playlist] has child playlists that a folder export would include. */
    fun hasChildren(playlist: Playlist) = playlistTreeRepository.childrenOf(playlist).isNotEmpty()

    /**
     * Ask the user for a folder to import.
     *
     * @param parent The [Playlist] to import into, or null for the top level.
     */
    fun requestImport(parent: Playlist?) {
        L.d("Requesting a folder import into $parent")
        importRequest.put(ImportRequest(parent?.uid))
    }

    /** List the folder at [treeUri] so the user can choose what to import from it. */
    fun scanFolder(treeUri: Uri, parentUid: Music.UID?) {
        AppScope.launch {
            val scan = importer.scan(treeUri)
            if (scan == null) {
                message.put(FolderMessage.ImportFailed)
            } else {
                question.value = FolderQuestion.Items(scan, parentUid)
            }
        }
    }

    /** Import what is ticked in [items]. */
    fun answer(items: FolderQuestion.Items) {
        if (!close(items)) return
        importFolder(items.scan, items.parentUid, items.selected, items.wrap, items.sync)
    }

    /** Go on with a sync, handling its conflicts as chosen in [conflicts]. */
    fun answer(conflicts: FolderQuestion.Conflicts) {
        if (!close(conflicts)) return
        askDeletions(conflicts.plan, conflicts.choice)
    }

    /**
     * Finish a sync.
     *
     * @param deletions The answered question.
     * @param selected The playlists to delete.
     */
    fun answer(deletions: FolderQuestion.Deletions, selected: List<Playlist>) {
        if (!close(deletions)) return
        val plan = if (selected.isEmpty()) deletions.plan else deletions.plan.deleting(selected)
        applySync(plan, deletions.choice, selected.isNotEmpty())
    }

    /** Stop the import or sync that asked [question]. */
    fun cancel(question: FolderQuestion) {
        if (!close(question)) return
        // By now the user may expect that the sync was done.
        if (question !is FolderQuestion.Items) message.put(FolderMessage.SyncCancelled)
    }

    /** Take [question] away. Returns false if it was already answered. */
    private fun close(question: FolderQuestion) = this.question.compareAndSet(question, null)

    /**
     * Import the [selected] items of [scan], wrapped in one playlist if [wrap]. With [sync],
     * playlists linked to MediaMonkey are updated in place instead of copied.
     */
    private fun importFolder(
        scan: PlaylistFolderImporter.Scan,
        parentUid: Music.UID?,
        selected: List<PlaylistDocument>,
        wrap: Boolean,
        sync: Boolean,
    ) {
        AppScope.launch {
            val parent = parentUid?.let { musicRepository.library?.findPlaylist(it) }
            if (sync) {
                val plan = this@PlaylistFolderViewModel.sync.plan(scan, selected, wrap, parent)
                when {
                    plan == null -> message.put(FolderMessage.ImportFailed)
                    plan.conflicts.isNotEmpty() -> question.value = FolderQuestion.Conflicts(plan)
                    else -> askDeletions(plan, PlaylistFolderSync.ConflictChoice.OVERWRITE)
                }
                return@launch
            }
            val result = importer.import(scan, selected, wrap, parent)
            message.put(
                if (result != null) {
                    FolderMessage.Imported(result.playlists, result.missingSongs)
                } else {
                    FolderMessage.ImportFailed
                },
            )
        }
    }

    /** Ask which playlists that MediaMonkey no longer has to delete, if there are any. */
    private fun askDeletions(
        plan: PlaylistFolderSync.Plan,
        choice: PlaylistFolderSync.ConflictChoice,
    ) {
        if (plan.missing.isEmpty()) {
            applySync(plan, choice, false)
        } else {
            question.value = FolderQuestion.Deletions(plan, choice)
        }
    }

    private fun applySync(
        plan: PlaylistFolderSync.Plan,
        choice: PlaylistFolderSync.ConflictChoice,
        delete: Boolean,
    ) {
        AppScope.launch {
            val result = sync.apply(plan, choice, delete)
            message.put(
                if (result != null) FolderMessage.Synced(result) else FolderMessage.ImportFailed,
            )
        }
    }

    /**
     * Write the playlists that MediaMonkey is not known to have like this into the folder at
     * [treeUri].
     */
    fun exportChanges(treeUri: Uri) {
        AppScope.launch {
            val result = changesExporter.export(treeUri)
            message.put(
                if (result != null) {
                    FolderMessage.ChangesExported(result.changed, result.deleted, result.held)
                } else {
                    FolderMessage.ExportFailed
                },
            )
        }
    }

    /** Export [playlist] and its descendants into the folder at [treeUri]. */
    fun exportFolder(playlist: Playlist, treeUri: Uri, config: ExportConfig, replace: Boolean) {
        AppScope.launch {
            val result = exporter.export(playlist, treeUri, config, replace)
            message.put(
                if (result != null) FolderMessage.Exported(result.playlists, result.isClean)
                else FolderMessage.ExportFailed,
            )
        }
    }

    /** A pending folder import into the playlist with [parentUid], or the top level if null. */
    data class ImportRequest(val parentUid: Music.UID?)
}

/** A question of an import or sync. It keeps what is ticked, so that it can be shown again. */
sealed interface FolderQuestion {
    /**
     * Which items of a scanned folder to import into the playlist with [parentUid], or into the top
     * level if null.
     */
    class Items(val scan: PlaylistFolderImporter.Scan, val parentUid: Music.UID?) : FolderQuestion {
        /** Whether to import the folder itself as one playlist that holds the items. */
        // Starts ticked if the folder has its own playlist file, as exported folders do.
        var wrap = scan.own != null

        /** Whether to update playlists that are linked to MediaMonkey instead of copying them. */
        var sync = scan.hasIds

        /** Whether each item is ticked. */
        val checked = BooleanArray(scan.items.size) { true }

        val selected: List<PlaylistDocument>
            get() = scan.items.filterIndexed { i, _ -> checked[i] }
    }

    /** What to do with the playlists that were changed on both sides. */
    class Conflicts(val plan: PlaylistFolderSync.Plan) : FolderQuestion {
        var choice = PlaylistFolderSync.ConflictChoice.MERGE
    }

    /** Which of the playlists that MediaMonkey no longer has to delete. */
    class Deletions(
        val plan: PlaylistFolderSync.Plan,
        val choice: PlaylistFolderSync.ConflictChoice,
    ) : FolderQuestion {
        /** Whether each playlist is ticked. */
        val checked = BooleanArray(plan.missing.size)

        val selected: List<Playlist>
            get() = plan.missing.filterIndexed { i, _ -> checked[i] }
    }
}

/** The outcome of a folder export or import. */
sealed interface FolderMessage {
    data class Exported(val playlists: Int, val isClean: Boolean) : FolderMessage

    data object ExportFailed : FolderMessage

    data class Imported(val playlists: Int, val missingSongs: Int) : FolderMessage

    data object ImportFailed : FolderMessage

    data object SyncCancelled : FolderMessage

    data class Synced(val result: PlaylistFolderSync.Result) : FolderMessage

    data class ChangesExported(val changed: Int, val deleted: Int, val held: Int) : FolderMessage
}
