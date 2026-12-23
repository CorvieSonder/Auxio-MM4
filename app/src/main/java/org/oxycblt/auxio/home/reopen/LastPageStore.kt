/*
 * Copyright (c) 2026 Auxio Project
 * LastPageStore.kt is part of Auxio.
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
 
package org.oxycblt.auxio.home.reopen

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.auxio.music.MusicType
import org.oxycblt.musikr.Music

/** Remembers what was open in the library between app restarts. */
class LastPageStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val preferences: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context)

    /** The tab that was shown in the home view, or null if there is none yet. */
    var tab: MusicType?
        get() =
            MusicType.fromIntCode(
                preferences.getInt(context.getString(R.string.set_key_last_tab), Int.MIN_VALUE),
            )
        set(value) = preferences.edit {
            putInt(context.getString(R.string.set_key_last_tab), value?.intCode ?: Int.MIN_VALUE)
        }

    /** The page that was open on top of the home view, or null if there was none. */
    var page: LastPage?
        get() =
            preferences
                .getString(context.getString(R.string.set_key_last_page), null)
                ?.let(LastPage::fromString)
        set(value) = preferences.edit {
            putString(context.getString(R.string.set_key_last_page), value?.toString())
        }
}

/**
 * A page that shows one item of the library.
 *
 * @param argument The name of the navigation argument that holds the [uid]. Every kind of page has
 *   its own, so this also tells what page it is. Unlike a resource ID, it does not change between
 *   versions of the app.
 * @param uid The [Music.UID] of the item.
 */
data class LastPage(val argument: String, val uid: Music.UID) {
    override fun toString() = "$argument$SEPARATOR$uid"

    companion object {
        private const val SEPARATOR = "="

        /** Read a page from its [toString] value. Returns null if it is not valid. */
        fun fromString(string: String): LastPage? {
            val uid = Music.UID.fromString(string.substringAfter(SEPARATOR, "")) ?: return null
            return LastPage(string.substringBefore(SEPARATOR), uid)
        }
    }
}
