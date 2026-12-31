/*
 * Copyright (c) 2026 Auxio Project
 * SharedUseTest.kt is part of Auxio.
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

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedUseTest {
    private val uses = SharedUse<String>()
    private val released = mutableListOf<Pair<String, Int>>()

    private fun start(key: String, added: Int) = uses.start(key) { added }

    private fun end(key: String) = uses.end(key) { released.add(key to it) }

    @Test
    fun end_onlyJob_releasesWhatWasAdded() {
        start("a", 2)
        end("a")
        assertEquals(listOf("a" to 2), released)
    }

    @Test
    fun end_otherJobRunning_releasesAfterTheLast() {
        start("a", 3)
        // The access is there already, so the second job adds nothing.
        start("a", 0)
        end("a")
        assertEquals(listOf<Pair<String, Int>>(), released)
        end("a")
        assertEquals(listOf("a" to 3), released)
    }

    @Test
    fun end_nothingAdded_releasesNothing() {
        start("a", 0)
        end("a")
        assertEquals(listOf<Pair<String, Int>>(), released)
    }

    @Test
    fun end_addedByLaterJob_releasesIt() {
        // Taking it failed for the first job.
        start("a", 0)
        start("a", 3)
        end("a")
        end("a")
        assertEquals(listOf("a" to 3), released)
    }

    @Test
    fun end_otherKey_isSeparate() {
        start("a", 3)
        start("b", 1)
        end("b")
        assertEquals(listOf("b" to 1), released)
    }

    @Test
    fun start_afterRelease_startsAnew() {
        start("a", 3)
        end("a")
        start("a", 0)
        end("a")
        assertEquals(listOf("a" to 3), released)
    }
}
