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

    /** Whether the queue was shuffled with similar songs spread out. */
    var spaced: Boolean
        get() = preferences.getBoolean(context.getString(R.string.set_key_spaced_shuffle), false)
        set(value) = preferences.edit {
            putBoolean(context.getString(R.string.set_key_spaced_shuffle), value)
        }

    /** Whether turning off random songs in between also removes the ones still to come. */
    val removeWhenOff: Boolean
        get() = preferences.getBoolean(context.getString(R.string.set_key_remove_every_other), true)

    /** The song that the active [QueueMode] was picked for, if it goes by that song. */
    var seed: Music.UID?
        get() =
            preferences.getString(context.getString(R.string.set_key_queue_seed), null)?.let {
                Music.UID.fromString(it)
            }
        set(value) = preferences.edit {
            putString(context.getString(R.string.set_key_queue_seed), value?.toString())
        }

    /** The genres and moods that [QueueMode.DECADE_SHUFFLE] never adds songs of. */
    var decadeExcluded: Set<Music.UID>
        get() = readUids(R.string.set_key_decade_exclude)
        set(value) = preferences.edit {
            putStringSet(
                context.getString(R.string.set_key_decade_exclude),
                value.mapTo(mutableSetOf()) { it.toString() },
            )
        }

    /** The songs that were added to the queue. */
    var added: AddedSongs
        get() =
            AddedSongs(
                extended = readUids(R.string.set_key_queue_extended),
                interleaved = readUids(R.string.set_key_queue_interleaved),
                queued = readUids(R.string.set_key_queue_queued),
                mixed = readUids(R.string.set_key_queue_mixed),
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
                context.getString(R.string.set_key_queue_queued),
                value.queued.mapTo(mutableSetOf()) { it.toString() },
            )
            putStringSet(
                context.getString(R.string.set_key_queue_mixed),
                value.mixed.mapTo(mutableSetOf()) { it.toString() },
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
 * The songs that a [QueueModeController] or the user added to the queue.
 *
 * @param extended The songs added to the end of the queue.
 * @param interleaved The random songs added between the songs of the queue.
 * @param queued The songs that the user added. The modes never remove or move them.
 * @param mixed The songs of a genre mix. Kept until the songs still to come are replaced.
 */
data class AddedSongs(
    val extended: Set<Music.UID> = emptySet(),
    val interleaved: Set<Music.UID> = emptySet(),
    val queued: Set<Music.UID> = emptySet(),
    val mixed: Set<Music.UID> = emptySet(),
) {
    /** Whether the given song was added to the queue. */
    operator fun contains(uid: Music.UID) = uid in queued || uid in mixed || isAutomatic(uid)

    /** Whether the given song was added to the queue by a mode, and not by the user. */
    fun isAutomatic(uid: Music.UID) = uid in extended || uid in interleaved

    /** Whether no songs were added to the queue. */
    fun isEmpty() =
        extended.isEmpty() && interleaved.isEmpty() && queued.isEmpty() && mixed.isEmpty()

    /** Keep only the songs that [predicate] is true for. */
    fun filter(predicate: (Music.UID) -> Boolean) =
        AddedSongs(
            extended.filterTo(mutableSetOf(), predicate),
            interleaved.filterTo(mutableSetOf(), predicate),
            queued.filterTo(mutableSetOf(), predicate),
            mixed.filterTo(mutableSetOf(), predicate),
        )

    /** Mark songs as added by the user, even if a mode added them before. */
    fun withQueued(uids: Set<Music.UID>): AddedSongs {
        val others = filter { it !in uids }
        return others.copy(queued = others.queued + uids)
    }
}
