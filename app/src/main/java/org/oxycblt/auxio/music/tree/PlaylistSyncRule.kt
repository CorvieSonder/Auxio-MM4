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

/**
 * The state to compare the name and songs of a playlist with in a sync.
 *
 * A new playlist is saved with its own state when it is exported. MediaMonkey may not have found
 * all of its songs, and does not confirm the playlist then. Those songs would look like ones that
 * were removed there, so the saved state does not count yet.
 *
 * A change that was sent and then undone here makes the playlist look unchanged. MediaMonkey may
 * have applied the change without confirming it, so what was sent counts instead. Otherwise the
 * sync would take the undone change back without a question.
 *
 * @param base The state that was saved for the playlist, or null if there is none.
 * @param linked Whether a sync has already found the playlist in MediaMonkey.
 * @param confirmed Whether MediaMonkey confirmed the change that was last sent.
 * @param current The playlist's state here.
 * @param sent The state that was last sent, or null if a sync confirmed it since.
 */
fun knownBaseOf(
    base: PlaylistState?,
    linked: Boolean,
    confirmed: Boolean,
    current: PlaylistState? = null,
    sent: PlaylistState? = null,
) =
    when {
        confirmed -> base
        !linked -> null
        sent != null && base.hasSongsOf(current) && !sent.hasSongsOf(current) -> sent
        else -> base
    }

/** Whether the name and songs are the same. The parent is synced on its own. */
private fun PlaylistState?.hasSongsOf(other: PlaylistState?) =
    this != null && other != null && name == other.name && songs == other.songs

/** What "Export playlist changes" does with a playlist. */
enum class ExportChoice {
    /** MediaMonkey has this state already. */
    SKIP,
    SEND,
    /** Not now: songs would look removed that are only on a storage that is not mounted. */
    HOLD,
}

/**
 * Decide whether to send a playlist to MediaMonkey.
 *
 * @param current The playlist's state here.
 * @param base The last state known to be in MediaMonkey, or null if the playlist is new.
 * @param sent The state that was last sent, or null if a sync confirmed it since.
 * @param known Whether MediaMonkey is known to have the playlist.
 * @param isAway Whether the song at a path is on a storage that is not mounted.
 */
fun exportChoiceOf(
    current: PlaylistState,
    base: PlaylistState?,
    sent: PlaylistState?,
    known: Boolean,
    isAway: (String) -> Boolean,
): ExportChoice {
    // What was sent may be applied or not, so going back to the base is a change too.
    val settled = if (known && sent == null) base else null
    val present = settled?.let { it.copy(songs = it.songs.filterNot(isAway)) }
    return when {
        current == present -> ExportChoice.SKIP
        (base?.songs.orEmpty() + sent?.songs.orEmpty()).any(isAway) -> ExportChoice.HOLD
        else -> ExportChoice.SEND
    }
}

/**
 * The ID for a change that is sent to MediaMonkey, as in "<series>.<number>".
 *
 * A new series starts once a sync confirmed the last change. So for a change of the same series as
 * the one it applied last, MediaMonkey knows that the base in the file is older than that one.
 *
 * The number is the time of the change. If it only counted up, then restoring an older backup of
 * the app could give the same ID to two changes, and MediaMonkey would ignore the second one.
 *
 * @param last The ID of the change that was last sent, or null if a sync confirmed it since.
 * @param repeated Whether the same change is sent again. It then keeps its ID.
 * @param now The current time in seconds.
 * @param newSeries Creates the name of a new series.
 */
fun changeIdAfter(last: String?, repeated: Boolean, now: Long, newSeries: () -> String): String {
    if (last == null) return "${newSeries()}.$now"
    if (repeated) return last
    // The clock may have been set back since.
    val number = maxOf(now, (last.substringAfterLast('.').toLongOrNull() ?: 0) + 1)
    return "${last.substringBeforeLast('.')}.$number"
}

/**
 * An entry of an incoming playlist.
 *
 * @param path The path of its song here, or null if there is none.
 * @param fileNames The file names that the entry can stand for, in lower case.
 */
data class IncomingEntry(val path: String?, val fileNames: Set<String>)

/**
 * The paths of [entries]. Those without a song here are left out, unless they are one of the [gone]
 * songs: ones that the playlist had here before, but that were deleted or are not reachable now.
 */
fun pathsOf(entries: List<IncomingEntry>, gone: List<String>): List<String> {
    val left = gone.toMutableList()
    return entries.mapNotNull { entry ->
        if (entry.path != null) return@mapNotNull entry.path
        val i = left.indexOfFirst { it.substringAfterLast('/').lowercase() in entry.fileNames }
        if (i >= 0) left.removeAt(i) else null
    }
}
