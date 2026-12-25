/*
 * Copyright (c) 2026 Auxio Project
 * SmartRuleJsonTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartRuleJsonTest {
    @Test
    fun rules_surviveSaving() {
        val conditions =
            SmartOperator.entries.map { operator ->
                val values =
                    when (operator.input) {
                        SmartOperator.Input.PICK -> listOf("Rock", "R&B \"x\"", "演歌")
                        SmartOperator.Input.TEXT -> listOf("live")
                        SmartOperator.Input.NONE -> listOf()
                    }
                SmartRule.Condition(SmartField.GROUPING, operator, values)
            }
        val rules =
            SmartRule.Group(
                SmartRule.Mode.ALL,
                conditions +
                    SmartRule.Group(SmartRule.Mode.ANY, conditions, disabled = true) +
                    SmartRule.Condition(SmartField.GENRE, SmartOperator.IS, listOf("Pop"), true) +
                    SmartRule.Group(SmartRule.Mode.ANY),
            )
        assertEquals(rules, SmartRuleJson.read(SmartRuleJson.write(rules).toString()))
    }

    @Test
    fun read_acceptsNavidromeLayout() {
        assertEquals(
            SmartRule.Group(
                SmartRule.Mode.ANY,
                listOf(SmartRule.Condition(SmartField.GENRE, SmartOperator.IS, listOf("Rock"))),
            ),
            SmartRuleJson.read("""{"any": [{"is": {"genre": "Rock"}}]}"""),
        )
    }

    @Test
    fun read_rejectsUnknownContent() {
        assertNull(SmartRuleJson.read("""{"version": 2, "all": []}"""))
        assertNull(SmartRuleJson.read("""{"all": [{"is": {"rating": "5"}}]}"""))
        assertNull(SmartRuleJson.read("""{"all": [{"near": {"genre": "Rock"}}]}"""))
        assertNull(SmartRuleJson.read("""{"all": [{"is": {"genre": []}}]}"""))
        assertNull(SmartRuleJson.read("""{"all": [], "sort": "title"}"""))
        assertNull(SmartRuleJson.read("""{"is": {"genre": "Rock"}}"""))
        assertNull(SmartRuleJson.read("not json"))
    }
}
