/*
 * Copyright (c) 2026 Auxio Project
 * QueueAlignmentTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.playback.service

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueAlignmentTest {
    @Test
    fun alignQueue_same() {
        assertArrayEquals(
            intArrayOf(0, 1, 2),
            alignQueue(listOf("a", "b", "c"), listOf("a", "b", "c")),
        )
    }

    @Test
    fun alignQueue_removed() {
        val old = listOf("a", "b", "c", "d")
        assertArrayEquals(intArrayOf(1, 2, 3), alignQueue(old, listOf("b", "c", "d")))
        assertArrayEquals(intArrayOf(0, 3), alignQueue(old, listOf("a", "d")))
        assertArrayEquals(intArrayOf(0, 1, 2), alignQueue(old, listOf("a", "b", "c")))
    }

    @Test
    fun alignQueue_duplicates() {
        assertArrayEquals(
            intArrayOf(0, 2, 3),
            alignQueue(listOf("a", "b", "a", "c"), listOf("a", "a", "c")),
        )
    }

    @Test
    fun alignQueue_different() {
        assertNull(alignQueue(listOf("a", "b"), listOf("b", "a")))
        assertNull(alignQueue(listOf("a", "b"), listOf("a", "c")))
        assertNull(alignQueue(listOf("a"), listOf("a", "b")))
        assertNull(alignQueue(listOf(), listOf("a")))
        assertNull(alignQueue(listOf("a"), listOf()))
    }

    @Test
    fun removedRanges_all() {
        assertEquals(listOf<IntRange>(), removedRanges(intArrayOf(0, 1, 2), 3))
        assertEquals(listOf(0..1, 3..3, 5..6), removedRanges(intArrayOf(2, 4), 7))
        assertEquals(listOf(1..2), removedRanges(intArrayOf(0, 3), 4))
    }
}
