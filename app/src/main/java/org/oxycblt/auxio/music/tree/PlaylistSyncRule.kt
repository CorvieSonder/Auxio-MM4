/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistSyncRule.kt is part of Auxio.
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

/** What a sync does with the name and songs of a playlist that exists here. */
enum class SyncOutcome {
    /** Keep what is here. */
    KEEP,
    /** Take what MediaMonkey has. */
    TAKE,
    /** Both sides changed, so ask the user. */
    ASK,
}

/**
 * Decide what a sync does with a playlist.
 *
 * @param base The last state known to be in MediaMonkey, or null if the playlist was never synced.
 * @param current The playlist's state here.
 * @param name The playlist's name in MediaMonkey.
 * @param songs The paths of the songs that the playlist has in MediaMonkey.
 */
fun syncOutcomeOf(
    base: PlaylistState?,
    current: PlaylistState,
    name: String,
    songs: List<String>,
) =
    when {
        current.name == name && current.songs == songs -> SyncOutcome.KEEP
        // Never synced, so there is no telling which side is right.
        base == null -> if (current.songs.isEmpty()) SyncOutcome.TAKE else SyncOutcome.ASK
        base.name == name && base.songs == songs -> SyncOutcome.KEEP
        base.name == current.name && base.songs == current.songs -> SyncOutcome.TAKE
        else -> SyncOutcome.ASK
    }
