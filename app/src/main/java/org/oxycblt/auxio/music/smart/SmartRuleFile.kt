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
        try {
            smartPlaylistRepository.load()
            val saved = smartPlaylistRepository.saved
            val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            stream.use { it.write(toText(toJson(saved)).toByteArray()) }
            saved.size
        } catch (e: Exception) {
            L.e("Unable to export smart playlist rules")
            L.e(e.stackTraceToString())
            null
        }

    /** Read a file and work out what importing it would do, or null if it cannot be read. */
    suspend fun read(uri: Uri): Plan? =
        try {
            smartPlaylistRepository.load()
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
     */
    data class Plan(
        val added: List<SavedSmartPlaylist>,
        val replaced: List<SavedSmartPlaylist>,
        val skipped: List<String>,
    )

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
            // A playlist is only replaced once, even if the file has two with its name.
            val left = saved.toMutableList()
            val playlists = json.getJSONArray("playlists")
            for (i in 0 until playlists.length()) {
                val entry = playlists.getJSONObject(i)
                val name = entry.getString("name")
                val rules = entry.optJSONObject("rules")?.let(SmartRuleJson::read)
                if (rules == null) {
                    skipped.add(name)
                    continue
                }
                val auxioId = entry.optString("auxioId").ifEmpty { null }
                val mmId = entry.optString("mmId").ifEmpty { null }
                val existing =
                    left.find { it.uid.toString() == auxioId }
                        ?: left.find { mmId != null && it.mmId == mmId }
                        ?: left.find { it.name == name }
                val text = SmartRuleJson.write(rules).toString()
                if (existing != null) {
                    left.remove(existing)
                    replaced.add(
                        existing.copy(name = name, rules = text, mmId = mmId ?: existing.mmId),
                    )
                } else {
                    val taken = (saved + added).mapTo(mutableSetOf()) { it.uid }
                    val uid =
                        auxioId?.let(Music.UID::fromString)?.takeIf { it !in taken }
                            ?: SmartPlaylistRepository.newUid()
                    added.add(SavedSmartPlaylist(uid, name, text, mmId))
                }
            }
            return Plan(added, replaced, skipped)
        }
    }
}
