/*
 * Copyright (c) 2026 Auxio Project
 * PlayCounterTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.auto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.oxycblt.musikr.Music

class PlayCounterTest {
    private val a = song("00000000-0000-0000-0000-00000000000a")
    private val b = song("00000000-0000-0000-0000-00000000000b")
    private val counter = PlayCounter()

    private fun song(id: String) =
        requireNotNull(Music.UID.fromString("org.oxycblt.auxio:a10b-$id"))

    /** Start [uid] and count it. */
    private fun play(uid: Music.UID) {
        counter.onSongMaybeStarted(uid)
        position(0)
        counter.onCounted()
    }

    private fun position(positionMs: Long, previousMs: Long = 0) =
        counter.onPosition(positionMs, previousMs, durationMs = 200_000)

    @Test
    fun nextSong_isNotCountedYet() {
        play(a)
        assertTrue(counter.onSongMaybeStarted(b))
        assertFalse(counter.counted)
        position(0, previousMs = 100_000)
        assertFalse(counter.counted)
    }

    @Test
    fun sameSong_goesOnAfterEdit_staysCounted() {
        play(a)
        assertFalse(counter.onSongMaybeStarted(a))
        assertTrue(counter.counted)
        position(60_000, previousMs = 60_000)
        assertTrue(counter.counted)
    }

    @Test
    fun sameSong_editedBeforeTheMark_isStillToCount() {
        counter.onSongMaybeStarted(a)
        position(0)
        counter.onSongMaybeStarted(a)
        position(3_000, previousMs = 3_000)
        assertFalse(counter.counted)
    }

    @Test
    fun sameSong_startedAgain_countsAgain() {
        play(a)
        counter.onSongMaybeStarted(a)
        position(0, previousMs = 60_000)
        assertFalse(counter.counted)
    }

    @Test
    fun restoredSession_pastTheMark_isNotCountedAgain() {
        counter.onSongMaybeStarted(a)
        position(120_000)
        assertTrue(counter.counted)
    }

    @Test
    fun repeatedSong_countsAgain() {
        play(a)
        position(0, previousMs = 199_900)
        assertFalse(counter.counted)
    }

    @Test
    fun seekToStart_isNotCountedAgain() {
        play(a)
        position(0, previousMs = 100_000)
        assertTrue(counter.counted)
    }

    @Test
    fun seekWithinSong_isNotCountedAgain() {
        play(a)
        position(100_000, previousMs = 199_900)
        assertTrue(counter.counted)
    }
}
