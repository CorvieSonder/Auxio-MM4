/*
 * Copyright (c) 2026 Auxio Project
 * EditRule.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.write

import org.oxycblt.musikr.Music
import org.oxycblt.musikr.SongFile

/**
 * What a tag holds, in a form that can be compared: the names of the moods or genres, or the amount
 * of half stars as the only entry of a rating. Empty if the tag is missing.
 */
typealias TagValue = Set<String>

/**
 * An edit made in the app, and what is known about the file it belongs to.
 *
 * @param uid The song.
 * @param value The value given in the app.
 * @param before The values the file may hold before the edit is written. The first one is the last
 *   that did not come from the app. The others only count until the edit is written, such as an
 *   earlier edit. Null if they are not known, as for edits made before they were remembered.
 * @param written Whether nothing is left to write.
 * @param writtenFileMs The date that the file had after the app last wrote to it, or tried to if
 *   the format cannot be written. Null if it never did.
 * @param changedMs When the edit was made.
 */
data class TagEditState(
    val uid: Music.UID,
    val value: TagValue,
    val before: Set<TagValue>?,
    val written: Boolean,
    val writtenFileMs: Long?,
    val changedMs: Long,
)

/** What to do with an edit made in the app, now that its file was read again. */
enum class EditOutcome {
    /** The file holds the edit. */
    DONE,
    /** The file holds the edit, and held it before too, so the edit is not needed anymore. */
    OBSOLETE,
    /** The file is as the app left it, so there is nothing new to decide. */
    KEEP,
    /** The file does not hold the edit yet, or lost it to an older copy. */
    WRITE,
    /** The file was changed by another program after the edit. */
    FILE_WINS,
}

/**
 * Decide between an edit made in the app and the value in the file, so that the newer one wins.
 *
 * @param edit The value given in the app.
 * @param before See [TagEditState.before].
 * @param copies The values that the files of this song hold now, the shown one first.
 * @param untouched Whether the shown file is still as the app's last write left it.
 */
fun outcomeOf(
    edit: TagValue,
    before: Set<TagValue>?,
    copies: List<TagValue>,
    untouched: Boolean,
) =
    when {
        copies.first() == edit ->
            if (before != null && edit in before) EditOutcome.OBSOLETE else EditOutcome.DONE
        untouched -> EditOutcome.KEEP
        // Which copy of a song is shown can differ each time, so any of them will do.
        before == null || copies.any { it == edit || it in before } -> EditOutcome.WRITE
        else -> EditOutcome.FILE_WINS
    }

/**
 * The result of [checkEdits].
 *
 * @param changed The edits to store again.
 * @param removed The edits to remove.
 * @param fileWins How many of [removed] differ from the file, so that the song looks different now.
 * @param unwritten Whether any edit still has to be written, no matter if it is in [changed].
 */
data class EditCheck(
    val changed: List<TagEditState>,
    val removed: List<TagEditState>,
    val fileWins: Int,
    val unwritten: Boolean = false,
)

/**
 * Compare edits with the files that were just read.
 *
 * @param edits The stored edits.
 * @param files The files of each song. Edits of songs without any are left alone.
 * @param loadStartMs When reading the files began.
 * @param valueOf Gets the value to compare from a file.
 */
fun checkEdits(
    edits: List<TagEditState>,
    files: Map<Music.UID, List<SongFile>>,
    loadStartMs: Long,
    valueOf: (SongFile) -> TagValue,
): EditCheck {
    val changed = mutableListOf<TagEditState>()
    val removed = mutableListOf<TagEditState>()
    var fileWins = 0
    var unwritten = false
    for (edit in edits) {
        val songFiles = files[edit.uid] ?: continue
        val copies = songFiles.map(valueOf)
        val untouched =
            edit.writtenFileMs != null && edit.writtenFileMs == songFiles.first().modifiedMs
        // An edit made while the files were read is newer than anything found in them.
        val before =
            if (edit.changedMs >= loadStartMs) beforeWithCopies(edit, copies, untouched)
            else knownBefore(edit)
        val new =
            when (outcomeOf(edit.value, before, copies, untouched)) {
                EditOutcome.DONE -> edit.copy(before = before, written = true)
                EditOutcome.KEEP -> edit.copy(before = before)
                EditOutcome.WRITE ->
                    edit.copy(
                        before = before ?: (copies.toSet() - setOf(edit.value)),
                        written = false,
                    )
                EditOutcome.OBSOLETE -> null
                EditOutcome.FILE_WINS -> {
                    fileWins++
                    null
                }
            }
        if (new == null) removed.add(edit) else if (new != edit) changed.add(new)
        unwritten = unwritten || new?.written == false
    }
    return EditCheck(changed, removed, fileWins, unwritten)
}

/**
 * Get the values of [TagEditState.before] that still count. Once the edit is written, finding one
 * of the others means that another program went back to it.
 */
private fun knownBefore(edit: TagEditState) =
    if (edit.written) edit.before?.take(1)?.toSet() else edit.before

/** Add what was read from the files to the values that an edit made in the meantime replaces. */
private fun beforeWithCopies(
    edit: TagEditState,
    copies: List<TagValue>,
    untouched: Boolean,
): Set<TagValue>? {
    val before = edit.before ?: return null
    val found = copies.toSet() - setOf(edit.value)
    val shown = copies.first()
    // A new value from another program is the one to go back to, so it has to be first.
    val isNew = !untouched && shown != edit.value && shown !in before
    return if (isNew) found + before else before + found
}

/**
 * Get what to store when the user edits a tag.
 *
 * @param uid The song.
 * @param existing The stored edit of this tag, if there is one.
 * @param change The new value, or null to go back to the last one that did not come from the app.
 * @param file The value in the file, as of the last time it was read.
 * @param writable Whether the app can write into files of this format.
 * @param nowMs The current time.
 * @return The edit to store, or null to store none.
 */
fun editOf(
    uid: Music.UID,
    existing: TagEditState?,
    change: TagValue?,
    file: TagValue,
    writable: Boolean,
    nowMs: Long,
): TagEditState? {
    if (existing?.writtenFileMs == null || !writable) {
        // The file was never changed, so it still holds its own value.
        if (change == null || change == file) return null
        val before = if (existing != null && existing.before == null) null else setOf(file)
        return TagEditState(uid, change, before, false, existing?.writtenFileMs, nowMs)
    }
    // An earlier edit is in the file, so going back has to be written too.
    val original = existing.before?.firstOrNull()
    val value = change ?: original ?: return null
    // Until the new edit is written, the file still holds the earlier one.
    val before =
        knownBefore(existing)?.plus(setOf(existing.value, file))?.filterTo(mutableSetOf()) {
            it == original || it != value
        }
    return existing.copy(value = value, before = before, written = false, changedMs = nowMs)
}

/** Get the comparable form of moods or genres, no matter how the file splits or orders them. */
fun tagValueOf(names: List<String>): TagValue =
    names.flatMap { it.split(';') }.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

/** Converts [TagEditState.before] to text for the database. */
object TagValues {
    // Tags are read as lines of text, so neither of these can be part of a name.
    private const val NAME_SEPARATOR = "\n"
    private const val VALUE_SEPARATOR = "\u001E"

    fun encode(values: Set<TagValue>?) =
        values?.joinToString(VALUE_SEPARATOR) { it.joinToString(NAME_SEPARATOR) }

    fun decode(text: String?): Set<TagValue>? =
        text?.split(VALUE_SEPARATOR)?.mapTo(mutableSetOf()) { value ->
            value.split(NAME_SEPARATOR).filterTo(mutableSetOf()) { it.isNotEmpty() }
        }
}
