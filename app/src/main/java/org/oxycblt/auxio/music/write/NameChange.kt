/*
 * Copyright (c) 2026 Auxio Project
 * NameChange.kt is part of Auxio.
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

/**
 * A change to the moods or genres of songs. This is not the finished list, so that an edit never
 * takes back another one that was made shortly before it.
 *
 * @param add The names to add, if a song does not have them yet.
 * @param remove The names to remove. Letter case does not matter for both.
 */
data class NameChange(val add: List<String>, val remove: Set<String>) {
    /** Whether this changes no song at all. */
    val isEmpty: Boolean
        get() = add.isEmpty() && remove.isEmpty()

    /**
     * Make this change.
     *
     * @param current The names a song has now.
     * @return The names it should have. The same as [current] if there is nothing to change.
     */
    fun applyTo(current: List<String>): List<String> {
        val removeKeys = remove.mapTo(mutableSetOf()) { it.lowercase() }
        val result = current.filterTo(mutableListOf()) { it.lowercase() !in removeKeys }
        for (name in add) {
            if (result.none { it.equals(name, ignoreCase = true) }) {
                result.add(name)
            }
        }
        return result
    }
}
