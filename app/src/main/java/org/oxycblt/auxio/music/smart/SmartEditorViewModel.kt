/*
 * Copyright (c) 2026 Auxio Project
 * SmartEditorViewModel.kt is part of Auxio.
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

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.music.tree.PlaylistTreeRepository
import org.oxycblt.auxio.util.AppScope
import org.oxycblt.auxio.util.Event
import org.oxycblt.auxio.util.MutableEvent
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.tag.Name
import timber.log.Timber as L

/**
 * Holds the rules that are being edited in [SmartEditorFragment].
 *
 * A rule is addressed by its path: the index in the outermost group, then the index in the group
 * found there, and so on. The outermost group has an empty path.
 */
@HiltViewModel
class SmartEditorViewModel
@Inject
constructor(
    private val savedState: SavedStateHandle,
    private val musicRepository: MusicRepository,
    private val smartPlaylistRepository: SmartPlaylistRepository,
    private val playlistTreeRepository: PlaylistTreeRepository,
) : ViewModel(), MusicRepository.UpdateListener {
    /** The rules as they are now. */
    val rules: StateFlow<SmartRule.Group>
        field = MutableStateFlow(EMPTY)

    /** The amount of songs that match [rules], or null while it is not known. */
    val songCount: StateFlow<Int?>
        field = MutableStateFlow<Int?>(null)

    /** Whether the playlist is being saved. */
    val isSaving: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** Whether the last [save] worked. */
    val saveResult: Event<Boolean>
        field = MutableEvent<Boolean>()

    /** The name as it is now. */
    var name: String = ""
        set(value) {
            field = value
            savedState[KEY_NAME] = value
        }

    /** The path and contents of the condition being edited in [SmartConditionDialog]. */
    val editing: Editing?
        get() {
            val path = savedState.get<IntArray>(KEY_EDIT_PATH)?.toList() ?: return null
            return Editing(path, find(path) as? SmartRule.Condition)
        }

    private var uid: Music.UID? = null
    private var isStarted = false
    private var original = "" to EMPTY
    private var countJob: Job? = null

    init {
        musicRepository.addUpdateListener(this)
    }

    override fun onCleared() {
        musicRepository.removeUpdateListener(this)
    }

    override fun onMusicChanges(changes: MusicRepository.Changes) {
        if (changes.deviceLibrary) count()
    }

    /**
     * Start editing. Does nothing if editing was already started.
     *
     * @param playlistUid The [Music.UID] of the smart playlist to edit, or null to create one.
     * @return false if the playlist cannot be edited, as it does not exist or its rules were saved
     *   by a newer version.
     */
    fun start(playlistUid: Music.UID?): Boolean {
        if (isStarted) return true
        val keptRules = savedState.get<String>(KEY_ORIGINAL_RULES)?.let(SmartRuleJson::read)
        if (keptRules != null) {
            // The system had closed the app in the meantime. The playlists may not be loaded again
            // yet, so do not rely on them.
            setOriginal(savedState.get<String>(KEY_ORIGINAL_NAME).orEmpty(), keptRules)
        } else if (playlistUid != null) {
            val saved = smartPlaylistRepository.saved.find { it.uid == playlistUid } ?: return false
            setOriginal(saved.name, SmartRuleJson.read(saved.rules) ?: return false)
        } else {
            setOriginal("", EMPTY)
        }
        isStarted = true
        // A new playlist that was saved before the system closed the app has one too.
        uid = savedState.get<String>(KEY_UID)?.let(Music.UID::fromString) ?: playlistUid
        // Continue with the unsaved changes, if there are any.
        name = savedState[KEY_NAME] ?: original.first
        update(savedState.get<String>(KEY_RULES)?.let(SmartRuleJson::read) ?: original.second)
        return true
    }

    private fun setOriginal(name: String, rules: SmartRule.Group) {
        original = name to rules
        savedState[KEY_ORIGINAL_NAME] = name
        savedState[KEY_ORIGINAL_RULES] = SmartRuleJson.write(rules).toString()
    }

    /** Whether there is something to lose when the editor is closed. */
    fun hasChanges() =
        isStarted && (name.trim() != original.first || rules.value != original.second)

    /** Whether the name is already used by another playlist on the same level. */
    fun isNameTaken(): Boolean {
        val library = musicRepository.library ?: return false
        val parent = uid?.let(library::findPlaylist)?.let(playlistTreeRepository::parentOf)
        return playlistTreeRepository.childrenOf(parent).any {
            it.uid != uid && it.name.raw == name.trim()
        }
    }

    /** Whether there is a rule in effect. Without one, the playlist would always be empty. */
    fun canSave() = rules.value.hasEffect

    /** Save the playlist. The outcome goes to [saveResult]. */
    fun save() {
        if (isSaving.value) return
        isSaving.value = true
        val uid = uid ?: SmartPlaylistRepository.newUid()
        // Already now, as nothing is kept that changes while the app is in the background. Saving
        // again then updates the playlist instead of creating another one.
        this.uid = uid
        savedState[KEY_UID] = uid.toString()
        val name = name.trim()
        val rules = rules.value
        // Has to finish even if the app is closed right after this.
        AppScope.launch {
            val isSaved = write(uid, name, rules)
            withContext(Dispatchers.Main) {
                if (isSaved) setOriginal(name, rules)
                isSaving.value = false
                saveResult.put(isSaved)
            }
        }
    }

    private suspend fun write(uid: Music.UID, name: String, rules: SmartRule.Group) =
        try {
            smartPlaylistRepository.load()
            check(smartPlaylistRepository.isLoaded) { "The smart playlists could not be read" }
            val mmId = smartPlaylistRepository.saved.find { it.uid == uid }?.mmId
            val text = SmartRuleJson.write(rules).toString()
            musicRepository.saveSmartPlaylists(listOf(SavedSmartPlaylist(uid, name, text, mmId)))
            true
        } catch (e: Exception) {
            L.e("Unable to save the smart playlist")
            L.e(e.stackTraceToString())
            false
        }

    /** Switch the group at [path] between matching all and any of its rules. */
    fun toggleMode(path: List<Int>) =
        change(path) {
            val group = it as SmartRule.Group
            group.copy(
                mode =
                    if (group.mode == SmartRule.Mode.ALL) SmartRule.Mode.ANY
                    else SmartRule.Mode.ALL,
            )
        }

    /** Turn the rule at [path] on or off. */
    fun toggleDisabled(path: List<Int>) = change(path) { it.withDisabled(!it.disabled) }

    /** Remove the rule at [path]. */
    fun remove(path: List<Int>) = change(path) { null }

    /** Add an empty group to the group at [path]. */
    fun addGroup(path: List<Int>) =
        change(path) {
            val group = it as SmartRule.Group
            // A group inside another one is only useful if it combines its rules in the other way.
            val mode =
                if (group.mode == SmartRule.Mode.ALL) SmartRule.Mode.ANY else SmartRule.Mode.ALL
            group.copy(rules = group.rules + SmartRule.Group(mode))
        }

    /** Edit a new condition that is added to the group at [path] when it is confirmed. */
    fun startAdding(path: List<Int>) {
        savedState[KEY_EDIT_PATH] = path.toIntArray()
    }

    /** Edit the condition at [path]. */
    fun startEditing(path: List<Int>) {
        savedState[KEY_EDIT_PATH] = path.toIntArray()
    }

    /** Take over the condition edited in [SmartConditionDialog]. */
    fun finishEditing(condition: SmartRule.Condition) {
        val editing = editing ?: return
        change(editing.path) {
            if (editing.condition != null) condition.withDisabled(it.disabled)
            else
                (it as? SmartRule.Group)?.let { group ->
                    group.copy(rules = group.rules + condition)
                }
        }
        savedState.remove<IntArray>(KEY_EDIT_PATH)
    }

    /** Get the values of [field] in the library, sorted by name. */
    fun valuesOf(field: SmartField): List<SmartValue> {
        val library = musicRepository.library ?: return listOf()
        val tags =
            when (field) {
                SmartField.GENRE -> library.genres
                SmartField.GROUPING -> library.groupings
            }
        return tags
            .filter { it.name is Name.Known }
            .sortedBy { it.name }
            .map { SmartValue((it.name as Name.Known).raw, it.songs.size) }
    }

    /** Count the songs that match a single [condition]. */
    fun countOf(condition: SmartRule.Condition): Int {
        val library = musicRepository.library ?: return 0
        val rules = SmartRule.Group(SmartRule.Mode.ALL, listOf(condition.copy(disabled = false)))
        return smartPlaylistRepository.find(library, rules).size
    }

    private fun find(path: List<Int>): SmartRule? =
        path.fold(rules.value as SmartRule?) { rule, index ->
            (rule as? SmartRule.Group)?.rules?.getOrNull(index)
        }

    private fun change(path: List<Int>, transform: (SmartRule) -> SmartRule?) {
        update(rules.value.changed(path, transform) as? SmartRule.Group ?: EMPTY)
    }

    private fun update(new: SmartRule.Group) {
        rules.value = new
        savedState[KEY_RULES] = SmartRuleJson.write(new).toString()
        count()
    }

    private fun count() {
        countJob?.cancel()
        val rules = rules.value
        countJob =
            viewModelScope.launch(Dispatchers.Default) {
                songCount.value =
                    musicRepository.library?.let { smartPlaylistRepository.find(it, rules).size }
            }
    }

    /**
     * A condition being edited.
     *
     * @param path The path of the condition, or of the group to add it to if it is new.
     * @param condition The condition as it was, or null if it is new.
     */
    data class Editing(val path: List<Int>, val condition: SmartRule.Condition?)

    private companion object {
        val EMPTY = SmartRule.Group(SmartRule.Mode.ALL)
        const val KEY_UID = "uid"
        const val KEY_NAME = "name"
        const val KEY_RULES = "rules"
        const val KEY_ORIGINAL_NAME = "originalName"
        const val KEY_ORIGINAL_RULES = "originalRules"
        const val KEY_EDIT_PATH = "editPath"
    }
}

/**
 * A value that can be picked for a condition.
 *
 * @param name The value.
 * @param count The amount of songs with it.
 */
data class SmartValue(val name: String, val count: Int)
