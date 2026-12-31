/*
 * Copyright (c) 2026 Auxio Project
 * SmartRuleFile.kt is part of Auxio.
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

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.util.withUriAccess
import org.oxycblt.musikr.Music
import timber.log.Timber as L

/**
 * Exports the rules of smart playlists to a file and imports them again. The file is also written
 * and read by the MediaMonkey script AutoPlaylistRules.vbs:
 * ```
 * {"format": "auxio-smart-playlists", "version": 1, "playlists": [
 *     {"name": "Rock", "auxioId": "…", "mmId": "12", "rules": {"version": 1, "all": […]}},
 *     {"name": "Loud", "mmId": "13", "unsupported": ["Rating"]}
 * ]}
 * ```
 */
class SmartRuleFile
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val smartPlaylistRepository: SmartPlaylistRepository,
) {
    /**
     * Write every smart playlist to a file.
     *
     * @return The amount of playlists written, or null if that failed.
     */
    suspend fun write(uri: Uri): Int? =
        context.withUriAccess(uri) {
            try {
                smartPlaylistRepository.load()
                check(smartPlaylistRepository.isLoaded) { "The smart playlists could not be read" }
                val saved = smartPlaylistRepository.saved
                val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                stream.use { it.write(toText(toJson(saved)).toByteArray()) }
                saved.size
            } catch (e: Exception) {
                L.e("Unable to export smart playlist rules")
                L.e(e.stackTraceToString())
                null
            }
        }

    /** Read a file and work out what importing it would do, or null if it cannot be read. */
    suspend fun read(uri: Uri): Plan? =
        try {
            smartPlaylistRepository.load()
            check(smartPlaylistRepository.isLoaded) { "The smart playlists could not be read" }
            val stream = requireNotNull(context.contentResolver.openInputStream(uri))
            val text = stream.use { it.readBytes().decodeToString() }
            plan(JSONObject(text.removePrefix("\uFEFF")), smartPlaylistRepository.saved)
        } catch (e: Exception) {
            L.e("Unable to read smart playlist rules")
            L.e(e.stackTraceToString())
            null
        }

    /** Save the playlists of a [Plan]. */
    suspend fun apply(plan: Plan) {
        musicRepository.saveSmartPlaylists(plan.added + plan.replaced)
    }

    /**
     * What an import does.
     *
     * @param added Playlists that do not exist yet.
     * @param replaced Playlists that exist and get the rules and name of the file.
     * @param skipped The names of playlists with rules that this version does not know.
     * @param losses What the playlists in [replaced] would lose.
     */
    data class Plan(
        val added: List<SavedSmartPlaylist>,
        val replaced: List<SavedSmartPlaylist>,
        val skipped: List<String>,
        val losses: List<Loss>,
    ) {
        /** Get a copy of this plan that leaves the playlists that would lose something as is. */
        fun withoutLosses(): Plan {
            val losing = losses.mapTo(mutableSetOf()) { it.uid }
            return copy(replaced = replaced.filter { it.uid !in losing }, losses = listOf())
        }
    }

    /**
     * Conditions that a playlist has, but not the file that would replace its rules. MediaMonkey
     * leaves out genres that it does not have and rules that are turned off, so they are missing
     * once its export is imported again.
     *
     * @param uid The [Music.UID] of the playlist.
     * @param name The current name of the playlist.
     * @param conditions The missing conditions, only with the values that are missing.
     */
    data class Loss(
        val uid: Music.UID,
        val name: String,
        val conditions: List<SmartRule.Condition>,
    )

    /** A playlist in a file. The [rules] are null if this version does not support them. */
    private class Entry(json: JSONObject) {
        val name: String = json.getString("name")
        val rules = json.optJSONObject("rules")?.let(SmartRuleJson::read)
        val auxioId = json.idOrNull("auxioId")
        val mmId = json.idOrNull("mmId")
    }

    companion object {
        const val MIME_TYPE = "application/json"
        private const val FORMAT = "auxio-smart-playlists"
        private const val VERSION = 1

        /** Put smart playlists into the form of the file. */
        fun toJson(saved: List<SavedSmartPlaylist>): JSONObject {
            val playlists = JSONArray()
            for (playlist in saved) {
                val json = JSONObject().put("name", playlist.name)
                json.put("auxioId", playlist.uid.toString())
                playlist.mmId?.let { json.put("mmId", it) }
                playlists.put(json.put("rules", JSONObject(playlist.rules)))
            }
            return JSONObject()
                .put("format", FORMAT)
                .put("version", VERSION)
                .put("playlists", playlists)
        }

        /**
         * Turn the contents of a file into text that only has ASCII characters. MediaMonkey's
         * scripts have no reliable way to read anything else.
         */
        fun toText(json: JSONObject) = buildString {
            for (char in json.toString(2)) {
                // Other characters only appear inside of strings, where they can be escaped.
                if (char.code < 128) append(char)
                else append("\\u%04x".format(Locale.ROOT, char.code))
            }
        }

        /** Compare the contents of a file with the smart playlists that exist. */
        fun plan(json: JSONObject, saved: List<SavedSmartPlaylist>): Plan {
            require(json.optString("format") == FORMAT) { "Not a file with smart playlists" }
            require(json.optInt("version", VERSION) <= VERSION) { "Made by a newer version" }
            val added = mutableListOf<SavedSmartPlaylist>()
            val replaced = mutableListOf<SavedSmartPlaylist>()
            val skipped = mutableListOf<String>()
            val losses = mutableListOf<Loss>()
            val playlists = json.getJSONArray("playlists")
            val entries = (0 until playlists.length()).map { Entry(playlists.getJSONObject(it)) }
            val matches = match(entries, saved)
            for (entry in entries) {
                val name = entry.name
                val rules = entry.rules
                if (rules == null) {
                    skipped.add(name)
                    continue
                }
                val mmId = entry.mmId
                val existing = matches[entry]
                val text = SmartRuleJson.write(rules).toString()
                if (existing != null) {
                    val lost = SmartRuleJson.read(existing.rules)?.let { lostConditions(it, rules) }
                    if (!lost.isNullOrEmpty()) {
                        losses.add(Loss(existing.uid, existing.name, lost))
                    }
                    replaced.add(
                        existing.copy(name = name, rules = text, mmId = mmId ?: existing.mmId),
                    )
                } else {
                    val taken = (saved + added).mapTo(mutableSetOf()) { it.uid }
                    val uid =
                        entry.auxioId?.let(Music.UID::fromString)?.takeIf { it !in taken }
                            ?: SmartPlaylistRepository.newUid()
                    added.add(SavedSmartPlaylist(uid, name, text, mmId))
                }
            }
            return Plan(added, replaced, skipped, losses)
        }

        /**
         * Find the existing playlist that each entry of a file belongs to. IDs count before names
         * in the whole file, as a playlist can have the former name of another one. Each playlist
         * is only used once, even if the file has two with its name.
         */
        private fun match(
            entries: List<Entry>,
            saved: List<SavedSmartPlaylist>,
        ): Map<Entry, SavedSmartPlaylist> {
            val left = saved.toMutableList()
            val matches = mutableMapOf<Entry, SavedSmartPlaylist>()
            fun matchBy(entries: List<Entry>, isMatch: (Entry, SavedSmartPlaylist) -> Boolean) {
                for (entry in entries) {
                    if (entry in matches) continue
                    val found = left.find { isMatch(entry, it) } ?: continue
                    left.remove(found)
                    matches[entry] = found
                }
            }
            matchBy(entries) { entry, playlist -> playlist.uid.toString() == entry.auxioId }
            matchBy(entries) { entry, playlist ->
                entry.mmId != null && playlist.mmId == entry.mmId
            }
            // The ones that are skipped go first, so that no other entry with the same name
            // replaces their playlist.
            matchBy(entries.sortedBy { it.rules != null }) { entry, playlist ->
                playlist.name == entry.name
            }
            return matches
        }

        private fun JSONObject.idOrNull(key: String) =
            if (isNull(key)) null else optString(key).ifEmpty { null }

        /**
         * Get the conditions of [old] that are not in [new]. Only looks at the conditions and not
         * at the groups they are in, as MediaMonkey groups some of them differently.
         */
        private fun lostConditions(
            old: SmartRule.Group,
            new: SmartRule.Group,
        ): List<SmartRule.Condition> {
            val kept = new.conditions().flatMapTo(mutableSetOf()) { it.keys() }
            return old.conditions().mapNotNull { condition ->
                if (condition.values.isEmpty()) {
                    condition.takeIf { it.keys().single() !in kept }
                } else {
                    val lost = condition.values.filter { condition.keyOf(it) !in kept }
                    if (lost.isEmpty()) null else condition.copy(values = lost)
                }
            }
        }

        /** Get every condition in this group. The ones in a disabled group are disabled too. */
        private fun SmartRule.Group.conditions(
            parentDisabled: Boolean = false,
        ): List<SmartRule.Condition> {
            val groupDisabled = parentDisabled || disabled
            return rules.flatMap {
                when (it) {
                    is SmartRule.Group -> it.conditions(groupDisabled)
                    is SmartRule.Condition ->
                        listOf(it.copy(disabled = groupDisabled || it.disabled))
                }
            }
        }

        private fun SmartRule.Condition.keys() =
            if (values.isEmpty()) listOf(keyOf(null)) else values.map { keyOf(it) }

        private fun SmartRule.Condition.keyOf(value: String?) =
            Triple(field, operator, value?.let(SmartText::fold))
    }
}
