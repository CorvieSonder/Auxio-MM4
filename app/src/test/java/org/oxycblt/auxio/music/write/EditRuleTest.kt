/*
 * Copyright (c) 2026 Auxio Project
 * EditRuleTest.kt is part of Auxio.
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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.SongFile
import org.oxycblt.musikr.fs.Components
import org.oxycblt.musikr.fs.Path
import org.oxycblt.musikr.fs.Volume

class EditRuleTest {
    private val calm = setOf("Calm")
    private val happy = setOf("Happy")
    private val sad = setOf("Sad")

    private fun outcome(
        edit: TagValue,
        before: Set<TagValue>?,
        vararg copies: TagValue,
        untouched: Boolean = false,
    ) = outcomeOf(edit, before, copies.toList(), untouched)

    @Test
    fun fileHoldsEdit() {
        assertEquals(EditOutcome.DONE, outcome(calm, setOf(happy), calm))
        assertEquals(EditOutcome.DONE, outcome(calm, null, calm))
        assertEquals(EditOutcome.OBSOLETE, outcome(calm, setOf(calm), calm))
    }

    @Test
    fun fileHoldsOldValue() {
        assertEquals(EditOutcome.WRITE, outcome(calm, setOf(happy), happy))
        assertEquals(EditOutcome.WRITE, outcome(calm, setOf(emptySet()), emptySet()))
        assertEquals(EditOutcome.WRITE, outcome(calm, null, happy))
    }

    @Test
    fun fileHoldsNewValue() {
        assertEquals(EditOutcome.FILE_WINS, outcome(calm, setOf(happy), sad))
        assertEquals(EditOutcome.FILE_WINS, outcome(calm, setOf(happy), emptySet()))
        assertEquals(EditOutcome.FILE_WINS, outcome(emptySet(), setOf(happy), sad))
    }

    @Test
    fun secondEditSurvivesFirstWrite() {
        // Happy in the file, Calm written by the app, then Sad given but not written yet.
        assertEquals(EditOutcome.KEEP, outcome(sad, setOf(happy), calm, untouched = true))
    }

    @Test
    fun anyCopyCounts() {
        assertEquals(EditOutcome.WRITE, outcome(calm, setOf(happy), sad, happy))
        assertEquals(EditOutcome.WRITE, outcome(calm, setOf(happy), sad, calm))
        assertEquals(EditOutcome.FILE_WINS, outcome(calm, setOf(happy), sad, sad))
    }

    @Test
    fun values_ignoreOrderAndSplitting() {
        assertEquals(tagValueOf(listOf("A; B")), tagValueOf(listOf(" B", "A")))
        assertEquals(setOf("A/B"), tagValueOf(listOf("A/B;")))
        assertEquals(emptySet<String>(), tagValueOf(listOf(" ")))
    }

    @Test
    fun values_encode() {
        for (values in listOf(setOf(setOf("A", "B"), emptySet(), setOf("C")), setOf(emptySet()))) {
            assertEquals(values, TagValues.decode(TagValues.encode(values)))
        }
        assertNull(TagValues.decode(TagValues.encode(null)))
        // The value that was shown first has to stay first.
        val decoded = TagValues.decode(TagValues.encode(linkedSetOf(sad, calm, happy)))
        assertEquals(sad, decoded?.first())
    }

    private val uid =
        requireNotNull(Music.UID.fromString("uas00000000-0000-0000-0000-00000000000a"))
    private val volume =
        object : Volume.Internal {
            override val mediaStoreName = null
            override val components = null

            override fun resolveName(context: android.content.Context) = ""
        }

    private fun edit(
        value: TagValue,
        before: Set<TagValue>?,
        written: Boolean = false,
        writtenFileMs: Long? = null,
        changedMs: Long = 10,
    ) = TagEditState(uid, value, before, written, writtenFileMs, changedMs)

    /** Check [edit] against one file, with loading started at 100. */
    private fun check(edit: TagEditState, genre: String, modifiedMs: Long = 50): EditCheck {
        val path = Path(volume, Components.parseUnix("a.mp3"))
        val file = SongFile(uid, path, modifiedMs, 1000, emptyMap(), listOf(genre))
        return checkEdits(listOf(edit), mapOf(uid to listOf(file)), 100) { tagValueOf(it.genres) }
    }

    @Test
    fun check_writesAgainAfterOldCopy() {
        val old = edit(calm, setOf(happy), written = true, writtenFileMs = 40)
        assertEquals(listOf(old.copy(written = false)), check(old, "Happy").changed)
    }

    @Test
    fun check_keepsFileThatReadsBackDifferently() {
        val old = edit(calm, setOf(happy), written = true, writtenFileMs = 50)
        assertEquals(EditCheck(emptyList(), emptyList(), 0), check(old, "Calmer"))
    }

    @Test
    fun check_removesReplacedEdit() {
        val old = edit(calm, setOf(happy), written = true, writtenFileMs = 40)
        assertEquals(EditCheck(emptyList(), listOf(old), 1), check(old, "Sad"))
    }

    @Test
    fun check_remembersUnknownValue() {
        val old = edit(calm, null, written = true)
        val changed = check(old, "Happy").changed.single()
        assertEquals(old.copy(before = setOf(happy), written = false), changed)
        // From now on, a change by another program is noticed.
        assertEquals(1, check(changed, "Sad").fileWins)
    }

    @Test
    fun check_keepsEditMadeWhileLoading() {
        val new = edit(calm, setOf(happy), changedMs = 120)
        assertEquals(listOf(new.copy(before = setOf(happy, sad))), check(new, "Sad").changed)
    }

    @Test
    fun check_ignoresMissingSongs() {
        val result = checkEdits(listOf(edit(calm, setOf(happy))), emptyMap(), 100) { calm }
        assertEquals(EditCheck(emptyList(), emptyList(), 0), result)
    }

    private fun editOf(
        existing: TagEditState?,
        change: TagValue?,
        writable: Boolean = true,
        file: TagValue = happy,
    ) = editOf(uid, existing, change, file, writable, nowMs = 20)

    @Test
    fun edit_new() {
        assertEquals(edit(calm, setOf(happy), changedMs = 20), editOf(null, calm))
        assertNull(editOf(null, happy))
        assertNull(editOf(null, null))
    }

    @Test
    fun edit_undoneBeforeWriting() {
        assertNull(editOf(edit(calm, setOf(happy)), happy))
        assertNull(editOf(edit(calm, setOf(happy)), null))
    }

    @Test
    fun edit_undoneAfterWriting() {
        val written = edit(calm, setOf(happy), written = true, writtenFileMs = 15)
        val undone = edit(happy, setOf(happy, calm), writtenFileMs = 15, changedMs = 20)
        assertEquals(undone, editOf(written, happy))
        assertEquals(undone, editOf(written, null))
        // Once the file was read with it, it is not needed anymore.
        assertEquals(listOf(undone), check(undone, "Happy").removed)
        // Nothing was written into a file that the app cannot write.
        assertNull(editOf(written, null, writable = false))
    }

    @Test
    fun edit_secondKeepsOldValue() {
        val written = edit(calm, setOf(happy), written = true, writtenFileMs = 15)
        val second = edit(sad, setOf(happy, calm), writtenFileMs = 15, changedMs = 20)
        assertEquals(second, editOf(written, sad))
        // Going back skips the values given in the app.
        assertEquals(happy, editOf(second, null)?.value)
        assertEquals(happy, editOf(second, null, file = calm)?.value)
    }

    @Test
    fun edit_secondSurvivesOtherChangeOfFile() {
        // Calm was written, and another program changed another tag before Sad could be.
        val written = edit(calm, setOf(happy), written = true, writtenFileMs = 15)
        val second = requireNotNull(editOf(written, sad, file = calm))
        val result = check(second, "Calm")
        assertEquals(emptyList<TagEditState>(), result.removed)
        assertEquals(true, result.unwritten)
    }

    @Test
    fun edit_secondSurvivesSameValueInFile() {
        // Never written by the app, but another program gave the file the same value.
        val first = edit(calm, setOf(happy), written = true)
        val second = requireNotNull(editOf(first, sad, file = calm))
        assertEquals(setOf(calm), second.before)
        assertEquals(emptyList<TagEditState>(), check(second, "Calm").removed)
        // Once Sad is written, going back leads to the last value of the other program.
        val written = second.copy(written = true, writtenFileMs = 30)
        assertEquals(calm, editOf(written, null)?.value)
    }

    @Test
    fun check_acceptsEarlierEditFromOtherProgram() {
        // Calm and then Sad were written, and another program went back to Calm after that.
        val written = edit(sad, setOf(happy, calm), written = true, writtenFileMs = 40)
        assertEquals(1, check(written, "Calm").fileWins)
        assertEquals(0, check(written, "Happy").fileWins)
    }

    @Test
    fun check_goesBackToValueFoundWhileLoading() {
        // Another program changed Happy to Sad, but the app had not read that yet.
        val new = edit(calm, setOf(happy), changedMs = 120)
        assertEquals(sad, check(new, "Sad").changed.single().before?.first())
        // This one is only the earlier edit.
        val second = edit(sad, setOf(happy, calm), writtenFileMs = 40, changedMs = 120)
        assertEquals(EditCheck(emptyList(), emptyList(), 0, true), check(second, "Calm"))
    }

    @Test
    fun check_reportsEditsThatStillWait() {
        // Nothing to store, but it was not written the last time.
        val waiting = edit(calm, setOf(happy))
        assertEquals(EditCheck(emptyList(), emptyList(), 0, true), check(waiting, "Happy"))
        assertEquals(
            EditCheck(emptyList(), emptyList(), 0),
            check(waiting.copy(written = true), "Calm"),
        )
    }
}
