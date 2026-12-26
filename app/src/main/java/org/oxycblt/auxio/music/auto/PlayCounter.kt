/*
 * Copyright (c) 2026 Auxio Project
 * PlayCounter.kt is part of Auxio.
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

import org.oxycblt.musikr.Music

/**
 * Decides whether the current song still has to be counted as played. A song counts once each time
 * it starts, when it reaches [PLAYED_AFTER_MS].
 *
 * Knows nothing about the player, so that it can be tested without one.
 */
class PlayCounter {
    private var song: Music.UID? = null
    private var awaitingPosition = false

    /** Whether the current song was already counted since it started. */
    var counted = false
        private set

    /**
     * Playback may have moved to another song, started again, or just gone on with the same song.
     * Which one it was is only known with the next [onPosition].
     *
     * @return Whether it is another song.
     */
    fun onSongMaybeStarted(uid: Music.UID?): Boolean {
        awaitingPosition = true
        if (uid == song) {
            return false
        }
        song = uid
        counted = false
        return true
    }

    /**
     * The player reported a position.
     *
     * @param positionMs The new position.
     * @param previousMs Where playback was right before.
     * @param durationMs The length of the current song.
     */
    fun onPosition(positionMs: Long, previousMs: Long, durationMs: Long) {
        if (awaitingPosition) {
            awaitingPosition = false
            // If it is past the mark already, an earlier listen goes on, for example after an edit
            // or a restart of the app.
            counted = positionMs >= PLAYED_AFTER_MS
        } else if (previousMs >= durationMs - END_MS && positionMs < PLAYED_AFTER_MS) {
            // Went from the end to the start, so the song is repeated.
            counted = false
        }
    }

    fun onCounted() {
        counted = true
    }

    companion object {
        /** How far into a song playback has to be for the song to count as played. */
        const val PLAYED_AFTER_MS = 7000L
        /** How close to its end a song has to be for a jump to the start to be a repeat. */
        private const val END_MS = 2000L
    }
}
