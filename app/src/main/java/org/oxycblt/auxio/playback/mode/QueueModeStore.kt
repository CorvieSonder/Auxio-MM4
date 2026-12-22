/*
 * Copyright (c) 2026 Auxio Project
 * QueueModeStore.kt is part of Auxio.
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

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.musikr.Music

/** Remembers the state of a [QueueModeController] between app restarts. */
class QueueModeStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val preferences: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context)

    /** The active [QueueMode], or null if there is none. */
    var mode: QueueMode?
        get() {
            val name = preferences.getString(context.getString(R.string.set_key_queue_mode), null)
            return QueueMode.entries.find { it.name == name }
        }
        set(value) = preferences.edit {
            putString(
                context.getString(R.string.set_key_queue_mode),
                value?.takeIf { it.saved }?.name,
            )
        }

    /** Whether a random song is played between the songs of the queue. */
    var everyOther: Boolean
        get() =
            preferences.getBoolean(context.getString(R.string.set_key_every_other_shuffle), false)
        set(value) = preferences.edit {
            putBoolean(context.getString(R.string.set_key_every_other_shuffle), value)
        }

    /** The songs that were added to the queue. */
    var added: AddedSongs
        get() =
            AddedSongs(
                extended = readUids(R.string.set_key_queue_extended),
                interleaved = readUids(R.string.set_key_queue_interleaved),
                moved = readUids(R.string.set_key_queue_moved),
            )
        set(value) = preferences.edit {
            putStringSet(
                context.getString(R.string.set_key_queue_extended),
                value.extended.mapTo(mutableSetOf()) { it.toString() },
            )
            putStringSet(
                context.getString(R.string.set_key_queue_interleaved),
                value.interleaved.mapTo(mutableSetOf()) { it.toString() },
            )
            putStringSet(
                context.getString(R.string.set_key_queue_moved),
                value.moved.mapTo(mutableSetOf()) { it.toString() },
            )
        }

    private fun readUids(key: Int) =
        preferences.getStringSet(context.getString(key), null).orEmpty().mapNotNullTo(
            mutableSetOf(),
        ) {
            Music.UID.fromString(it)
        }
}

/**
 * The songs that a [QueueModeController] added to the queue.
 *
 * @param extended The songs added to the end of the queue.
 * @param interleaved The random songs added between the songs of the queue.
 * @param moved The songs of [interleaved] that were already in the queue and only brought forward,
 *   so they must not be lost when the random songs are removed.
 */
data class AddedSongs(
    val extended: Set<Music.UID> = emptySet(),
    val interleaved: Set<Music.UID> = emptySet(),
    val moved: Set<Music.UID> = emptySet(),
) {
    /** Whether the given song was added to the queue. */
    operator fun contains(uid: Music.UID) = uid in extended || uid in interleaved

    /** Whether no songs were added to the queue. */
    fun isEmpty() = extended.isEmpty() && interleaved.isEmpty()

    /** Keep only the songs that [predicate] is true for. */
    fun filter(predicate: (Music.UID) -> Boolean) =
        AddedSongs(
            extended.filterTo(mutableSetOf(), predicate),
            interleaved.filterTo(mutableSetOf(), predicate),
            moved.filterTo(mutableSetOf(), predicate),
        )
}
