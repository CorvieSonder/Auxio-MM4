/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistSyncRuleTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.tree

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSyncRuleTest {
    private fun state(name: String, vararg songs: String) =
        PlaylistState(name, null, songs.toList())

    private fun outcome(base: PlaylistState?, here: PlaylistState, there: PlaylistState) =
        syncOutcomeOf(base, here, there.name, there.songs)

    @Test
    fun sameOnBothSides() {
        val changed = state("P", "a", "b")
        assertEquals(SyncOutcome.KEEP, outcome(state("P", "a"), changed, changed))
        assertEquals(SyncOutcome.KEEP, outcome(null, changed, changed))
    }

    @Test
    fun neverSynced() {
        assertEquals(SyncOutcome.ASK, outcome(null, state("P", "a"), state("P", "b")))
        assertEquals(SyncOutcome.ASK, outcome(null, state("P", "a"), state("P")))
        assertEquals(SyncOutcome.TAKE, outcome(null, state("P"), state("P", "b")))
    }

    @Test
    fun changedOnOneSide() {
        val base = state("P", "a", "b")
        for (changed in listOf(state("P", "a"), state("P", "b", "a"), state("Q", "a", "b"))) {
            assertEquals(SyncOutcome.KEEP, outcome(base, changed, base))
            assertEquals(SyncOutcome.TAKE, outcome(base, base, changed))
        }
    }

    @Test
    fun changedOnBothSides() {
        val base = state("P", "a", "b")
        assertEquals(SyncOutcome.ASK, outcome(base, state("P", "a"), state("P", "b")))
        assertEquals(SyncOutcome.ASK, outcome(base, state("Q", "a", "b"), state("P", "b")))
    }
}
