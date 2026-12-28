/*
 * Copyright (c) 2026 Auxio Project
 * SmartPlaylistViewModel.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.smart

import android.net.Uri
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.oxycblt.auxio.util.AppScope
import org.oxycblt.auxio.util.Event
import org.oxycblt.auxio.util.MutableEvent
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import timber.log.Timber as L

/** Opens the editor of smart playlists, and exports and imports their rules. */
@HiltViewModel
class SmartPlaylistViewModel @Inject constructor(private val ruleFile: SmartRuleFile) :
    ViewModel() {
    /** A request to open the editor. */
    val editRequest: Event<EditRequest>
        field = MutableEvent<EditRequest>()

    /** Whether the open editor has changes that were not saved. */
    val editorHasChanges: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** A request to ask the user before the editor is closed. */
    val closeRequest: Event<Unit>
        field = MutableEvent<Unit>()

    /** What an import would do, until the user confirms or cancels it. */
    val importPlan: StateFlow<SmartRuleFile.Plan?>
        field = MutableStateFlow<SmartRuleFile.Plan?>(null)

    /** The outcome of an export or import. */
    val message: Event<Message>
        field = MutableEvent<Message>()

    /** Open the editor for [playlist], or for a new smart playlist if null. */
    fun openEditor(playlist: Playlist?) {
        L.d("Opening the smart playlist editor for $playlist")
        editRequest.put(EditRequest(playlist?.uid))
    }

    /** Set whether the open editor has changes that were not saved. */
    fun setEditorHasChanges(hasChanges: Boolean) {
        editorHasChanges.value = hasChanges
    }

    /** Ask the user before the editor is closed. */
    fun requestClose() {
        closeRequest.put(Unit)
    }

    /** Write the rules of every smart playlist to a file. */
    fun exportRules(uri: Uri) {
        AppScope.launch {
            val count = ruleFile.write(uri)
            message.put(if (count != null) Message.Exported(count) else Message.Failed)
        }
    }

    /** Read a file with rules and ask the user to confirm the import. */
    fun readRules(uri: Uri) {
        AppScope.launch {
            val plan = ruleFile.read(uri)
            if (plan != null) importPlan.value = plan else message.put(Message.Failed)
        }
    }

    /** Drop the import that waits to be confirmed. */
    fun cancelImport() {
        importPlan.value = null
    }

    /** Do the import that was confirmed. */
    fun applyImport(plan: SmartRuleFile.Plan) {
        importPlan.value = null
        AppScope.launch {
            try {
                ruleFile.apply(plan)
                message.put(Message.Imported(plan.added.size + plan.replaced.size))
            } catch (e: Exception) {
                L.e("Unable to save imported smart playlists")
                L.e(e.stackTraceToString())
                message.put(Message.Failed)
            }
        }
    }

    /**
     * A request to open the editor.
     *
     * @param uid The [Music.UID] of the smart playlist to edit, or null to create one.
     */
    data class EditRequest(val uid: Music.UID?)

    /** The outcome of an export or import. */
    sealed interface Message {
        data class Exported(val playlists: Int) : Message

        data class Imported(val playlists: Int) : Message

        data object Failed : Message
    }
}
