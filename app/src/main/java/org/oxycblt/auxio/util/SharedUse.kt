/*
 * Copyright (c) 2026 Auxio Project
 * SharedUse.kt is part of Auxio.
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
 
package org.oxycblt.auxio.util

/**
 * Lets several jobs share permissions for the same thing, so that the first one to finish does not
 * take them away from the others.
 */
class SharedUse<K> {
    private class Use(var jobs: Int, var added: Int)

    private val uses = mutableMapOf<K, Use>()

    /**
     * Start to use [key].
     *
     * @param take Takes the permissions that are missing, and returns them as flags. 0 if there are
     *   none, or if they could not be taken.
     */
    @Synchronized
    fun start(key: K, take: () -> Int) {
        val added = take()
        val use = uses.getOrPut(key) { Use(0, 0) }
        use.jobs++
        use.added = use.added or added
    }

    /**
     * Stop using [key]. Has to follow each [start].
     *
     * @param release Gives back the given permissions. Only called if this was the last job, and if
     *   any had to be taken.
     */
    @Synchronized
    fun end(key: K, release: (Int) -> Unit) {
        val use = uses[key] ?: return
        use.jobs--
        if (use.jobs > 0) return
        uses.remove(key)
        if (use.added != 0) release(use.added)
    }
}
