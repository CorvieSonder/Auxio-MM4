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

    /** Between an export and the next sync, once MediaMonkey confirmed the change. */
    @Test
    fun changedAfterConfirmedExport() {
        val sent = state("P", "a", "x")
        // Taken back in MediaMonkey, alone or with another change.
        assertEquals(SyncOutcome.TAKE, outcome(sent, sent, state("P", "a")))
        assertEquals(SyncOutcome.TAKE, outcome(sent, sent, state("P", "a", "b")))
        // Changed here once more.
        assertEquals(SyncOutcome.KEEP, outcome(sent, state("P", "a", "c"), sent))
    }

    /** A new playlist, of which MediaMonkey did not find the song "x". */
    @Test
    fun newPlaylistWithSongsNotFound() {
        val sent = state("P", "a", "x")
        val there = state("P", "a")
        val base = knownBaseOf(sent, linked = false, confirmed = false)
        assertEquals(SyncOutcome.ASK, outcome(base, sent, there))
        assertEquals(
            sent.songs,
            PlaylistMerge.merge(base?.songs ?: listOf(), sent.songs, there.songs),
        )
        // Nothing to ask if all of them were found, or once it was removed there.
        assertEquals(SyncOutcome.KEEP, outcome(base, sent, sent))
        assertEquals(SyncOutcome.TAKE, outcome(knownBaseOf(sent, false, true), sent, there))
        assertEquals(SyncOutcome.TAKE, outcome(knownBaseOf(sent, true, false), sent, there))
    }

    /** "b" was removed and "x" added and sent, then both were undone here. */
    @Test
    fun undoneAfterUnconfirmedExport() {
        val here = state("P", "a", "b")
        val sent = state("P", "a", "x")
        // MediaMonkey applied it, but did not find "x".
        val there = state("P", "a")
        val base = knownBaseOf(here, linked = true, confirmed = false, here, sent)
        assertEquals(SyncOutcome.ASK, outcome(base, here, there))
        assertEquals(
            here.songs,
            PlaylistMerge.merge(base?.songs ?: listOf(), here.songs, there.songs),
        )
        // MediaMonkey has not applied it, or applied all of it.
        assertEquals(SyncOutcome.KEEP, outcome(base, here, here))
        assertEquals(SyncOutcome.KEEP, outcome(base, here, sent))
    }

    /** A playlist that was synced before, to which "x" was added that MediaMonkey did not find. */
    @Test
    fun syncedPlaylistWithSongsNotFound() {
        val synced = state("P", "a")
        val sent = state("P", "a", "x")
        val base = knownBaseOf(synced, linked = true, confirmed = false, sent, sent)
        assertEquals(SyncOutcome.KEEP, outcome(base, sent, synced))
        // Without a change that was sent, a song missing there was removed there.
        val unsent = knownBaseOf(sent, linked = true, confirmed = false, sent, null)
        assertEquals(SyncOutcome.TAKE, outcome(unsent, sent, synced))
    }

    private val sd = "/storage/1234-ABCD/x.mp3"

    private fun export(
        current: PlaylistState,
        base: PlaylistState?,
        sent: PlaylistState? = null,
        known: Boolean = true,
        cardOut: Boolean = false,
    ) = exportChoiceOf(current, base, sent, known) { cardOut && it == sd }

    @Test
    fun exportUntilConfirmed() {
        val base = state("P", "a")
        val changed = state("P", "a", "b")
        assertEquals(ExportChoice.SKIP, export(base, base))
        assertEquals(ExportChoice.SEND, export(changed, base))
        assertEquals(ExportChoice.SEND, export(changed, base, sent = changed))
        // Taken back here after it was sent: MediaMonkey may have applied it.
        assertEquals(ExportChoice.SEND, export(base, base, sent = changed))
    }

    @Test
    fun exportNewPlaylist() {
        val new = state("P", "a")
        assertEquals(ExportChoice.SEND, export(new, null))
        assertEquals(ExportChoice.SEND, export(new, new, sent = new, known = false))
        assertEquals(ExportChoice.SEND, export(new, new, known = false))
    }

    @Test
    fun exportWithSongsMissing() {
        val base = state("P", "a", sd)
        // Deleted here: MediaMonkey removes it too.
        assertEquals(ExportChoice.SEND, export(state("P", "a"), base))
        // Only the card is out.
        assertEquals(ExportChoice.SKIP, export(state("P", "a"), base, cardOut = true))
        assertEquals(ExportChoice.HOLD, export(state("P", "a", "b"), base, cardOut = true))
        assertEquals(
            ExportChoice.HOLD,
            export(state("P", "a"), state("P", "a"), sent = base, cardOut = true),
        )
        // Other playlists are not affected.
        assertEquals(
            ExportChoice.SEND,
            export(state("P", "a", "b"), state("P", "a"), cardOut = true),
        )
    }

    @Test
    fun changeIds() {
        val first = changeIdAfter(null, false, 100) { "s" }
        assertEquals("s.100", first)
        assertEquals("s.100", changeIdAfter(first, true, 200) { "t" })
        assertEquals("s.200", changeIdAfter(first, false, 200) { "t" })
        assertEquals("t.200", changeIdAfter(null, false, 200) { "t" })
        // Always a new number, even right after the last change or if the clock was set back.
        assertEquals("s.101", changeIdAfter(first, false, 100) { "t" })
        assertEquals("s.101", changeIdAfter(first, false, 50) { "t" })
    }

    @Test
    fun pathsOfMissingSongs() {
        val entries =
            listOf(
                IncomingEntry("/music/a.mp3", setOf("a.mp3")),
                IncomingEntry(null, setOf("..\\\\x.mp3", "x.mp3")),
                IncomingEntry(null, setOf("never here.mp3")),
            )
        assertEquals(listOf("/music/a.mp3"), pathsOf(entries, listOf()))
        assertEquals(listOf("/music/a.mp3", "/sd/X.mp3"), pathsOf(entries, listOf("/sd/X.mp3")))
        // MediaMonkey removed it as well.
        assertEquals(listOf("/music/a.mp3"), pathsOf(entries.take(1), listOf("/sd/X.mp3")))
    }
}
