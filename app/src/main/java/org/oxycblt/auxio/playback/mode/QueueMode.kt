/*
 * Copyright (c) 2026 Auxio Project
 * QueueMode.kt is part of Auxio.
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

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.oxycblt.auxio.R

/**
 * Something the user should know about a [QueueMode].
 *
 * @param text The message to show.
 */
enum class QueueModeMessage(@StringRes val text: Int) {
    /** There are no songs left to extend the queue with. */
    LIBRARY_QUEUED(R.string.err_library_queued),
    /** There are no songs left to play between the songs of the queue. */
    NOTHING_BETWEEN(R.string.err_nothing_between),
    /** There are no more songs that share a genre. */
    NO_SAME_GENRE(R.string.err_no_same_genre),
    /** There are no more songs that share an artist. */
    NO_SAME_ARTIST(R.string.err_no_same_artist),
    /** The current song has no date. */
    NO_YEAR(R.string.err_no_year),
    /** The current song has no moods. */
    NO_MOOD(R.string.err_no_mood),
    /** The song or artist has no genres. */
    NO_GENRE(R.string.err_no_genre),
    /** There are no more songs from the same decade. */
    NO_SAME_DECADE(R.string.err_no_same_decade),
    /** There are no more songs that share a mood. */
    NO_SAME_MOOD(R.string.err_no_same_mood),
    /** The modes were turned off as something new was played. */
    RESET(R.string.msg_queue_mode_reset),
}

/**
 * What happens as the queue plays, beyond repeating. Only one can be active at a time. Modes that
 * replace songs are a kind of shuffle, the others cannot be active while repeating.
 *
 * @param title The name of the mode.
 * @param icon The icon of the mode, shown in place of the repeat icon.
 * @param saved Whether the mode is still active after the app restarts.
 * @param replaces Whether the mode replaces the songs still to come when it is picked. Its songs
 *   always go by the song that it was picked for.
 */
enum class QueueMode(
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    val saved: Boolean = true,
    val replaces: Boolean = false,
) {
    /** Add songs that share a genre before the queue runs out. */
    EXTEND_BY_GENRE(R.string.lbl_extend_by_genre, R.drawable.ic_queue_extend_24),
    /** Add songs that share an artist before the queue runs out. */
    EXTEND_BY_ARTIST(R.string.lbl_extend_by_artist, R.drawable.ic_queue_extend_24),
    /** Add random songs before the queue runs out. */
    EXTEND_RANDOMLY(R.string.lbl_extend_randomly, R.drawable.ic_queue_extend_24),
    /** Play songs from the same decade. */
    DECADE_SHUFFLE(R.string.lbl_decade_shuffle, R.drawable.ic_decade_24, replaces = true),
    /** Play songs that share a mood. */
    MOOD_SHUFFLE(R.string.lbl_mood_shuffle, R.drawable.ic_mood_24, replaces = true),
    /** Pause once the current song ends, then turn off. */
    END_AFTER_SONG(R.string.lbl_end_after_song, R.drawable.ic_end_after_song_24, saved = false);

    /** Whether the mode adds songs to the queue as it plays. */
    val extends: Boolean
        get() = this != END_AFTER_SONG
}
