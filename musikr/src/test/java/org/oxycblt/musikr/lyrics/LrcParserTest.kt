/*
 * Copyright (c) 2026 Auxio Project
 * LrcParserTest.kt is part of Auxio.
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
 
package org.oxycblt.musikr.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrcParserTest {
    private fun untimed(count: Int) = List(count) { "Line $it" }

    private fun timed(count: Int) = List(count) { "[00:${10 + it}.00]Timed $it" }

    private fun parsePlain(lines: List<String>) = LrcParser.parsePlain(lines.joinToString("\n"))

    @Test
    fun parsePlain_oneTimedLine() {
        assertNull(parsePlain(untimed(39) + "[2:30] Only one"))
    }

    @Test
    fun parsePlain_allTimed() {
        assertEquals(
            listOf(SyncedLine(10_000, "Timed 0"), SyncedLine(11_000, "Timed 1")),
            parsePlain(timed(2)),
        )
    }

    @Test
    fun parsePlain_half() {
        assertEquals(4, parsePlain(timed(4) + untimed(4))?.size)
        assertNull(parsePlain(timed(4) + untimed(5)))
    }

    @Test
    fun parsePlain_headersAndBlankLinesDoNotCount() {
        val headers = listOf("[ar:Artist]", "[ti:Title]", "[offset:+500]", "", "  ")
        assertEquals(
            listOf(SyncedLine(9_500, "Timed 0")),
            parsePlain(headers + timed(1)),
        )
    }

    @Test
    fun parsePlain_timesWithoutTextDoNotCount() {
        assertNull(parsePlain(listOf("[00:01.00]", "[00:02.00]", "[00:03.00]Timed") + untimed(2)))
    }

    @Test
    fun parsePlain_noTimes() {
        assertNull(parsePlain(untimed(3)))
        assertNull(LrcParser.parsePlain(""))
    }

    @Test
    fun parse_fewTimes() {
        assertEquals(
            listOf(SyncedLine(150_000, "Only one")),
            LrcParser.parse((untimed(39) + "[2:30] Only one").joinToString("\n")),
        )
    }

    @Test
    fun parse_severalTimesOnOneLine() {
        assertEquals(
            listOf(
                SyncedLine(1_000, "Chorus"),
                SyncedLine(2_000, "Verse"),
                SyncedLine(3_000, "Chorus"),
            ),
            LrcParser.parse("[00:01.00][00:03.00]Chorus\n[00:02.00]Verse"),
        )
    }
}
