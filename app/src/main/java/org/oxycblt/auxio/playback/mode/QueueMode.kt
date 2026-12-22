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
 * What happens as the queue plays, beyond repeating. Only one can be active at a time, and none can
 * be active while repeating.
 *
 * @param title The name of the mode.
 * @param icon The icon of the mode, shown in place of the repeat icon.
 * @param saved Whether the mode is still active after the app restarts.
 */
enum class QueueMode(
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    val saved: Boolean = true,
) {
    /** Add songs that share a genre before the queue runs out. */
    EXTEND_BY_GENRE(R.string.lbl_extend_by_genre, R.drawable.ic_queue_extend_24),
    /** Add songs that share an artist before the queue runs out. */
    EXTEND_BY_ARTIST(R.string.lbl_extend_by_artist, R.drawable.ic_queue_extend_24),
    /** Add random songs before the queue runs out. */
    EXTEND_RANDOMLY(R.string.lbl_extend_randomly, R.drawable.ic_queue_extend_24),
    /** Pause once the current song ends, then turn off. */
    END_AFTER_SONG(R.string.lbl_end_after_song, R.drawable.ic_end_after_song_24, saved = false),
}
