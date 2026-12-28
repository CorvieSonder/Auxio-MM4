/*
 * Copyright (c) 2026 Auxio Project
 * NameChangeTest.kt is part of Auxio.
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameChangeTest {
    @Test
    fun applyTo_twoEditsInARow_keepsBoth() {
        val first = NameChange(listOf("Calm"), setOf()).applyTo(listOf("Dark"))
        val second = NameChange(listOf("Happy"), setOf()).applyTo(first)
        assertEquals(listOf("Dark", "Calm", "Happy"), second)
    }

    @Test
    fun applyTo_removesInOtherLetterCase() {
        val change = NameChange(listOf(), setOf("CALM"))
        assertEquals(listOf("Dark"), change.applyTo(listOf("Calm", "Dark")))
    }

    @Test
    fun applyTo_addsInOtherLetterCase_keepsSpelling() {
        val change = NameChange(listOf("calm"), setOf())
        assertEquals(listOf("Calm", "Dark"), change.applyTo(listOf("Calm", "Dark")))
    }

    @Test
    fun applyTo_nothingToChange_isTheSame() {
        val current = listOf("Calm", "Dark")
        assertEquals(current, NameChange(listOf("Dark"), setOf("Happy")).applyTo(current))
    }

    @Test
    fun applyTo_removesAll_isEmpty() {
        assertEquals(listOf<String>(), NameChange(listOf(), setOf("Calm")).applyTo(listOf("Calm")))
    }

    @Test
    fun isEmpty_onlyWithoutNames() {
        assertTrue(NameChange(listOf(), setOf()).isEmpty)
        assertFalse(NameChange(listOf("Calm"), setOf()).isEmpty)
        assertFalse(NameChange(listOf(), setOf("Calm")).isEmpty)
    }
}
