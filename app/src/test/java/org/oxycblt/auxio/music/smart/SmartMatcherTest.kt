/*
 * Copyright (c) 2026 Auxio Project
 * SmartMatcherTest.kt is part of Auxio.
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
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SmartMatcherTest {
    private class Item(val id: Int, val genres: List<String>, val groupings: List<String>)

    private val items =
        listOf(
            Item(1, listOf("Rock"), listOf()),
            Item(2, listOf("Pop", "Rock"), listOf("Live")),
            Item(3, listOf("Synth-pop"), listOf("Live at home")),
            Item(4, listOf(), listOf()),
            Item(5, listOf("Énka"), listOf("Studio")),
        )
    private val matcher =
        SmartMatcher<Item> { item, field ->
            when (field) {
                SmartField.GENRE -> item.genres
                SmartField.GROUPING -> item.groupings
            }
        }

    private fun genre(operator: SmartOperator, vararg values: String) =
        SmartRule.Condition(SmartField.GENRE, operator, values.toList())

    private fun grouping(operator: SmartOperator, vararg values: String) =
        SmartRule.Condition(SmartField.GROUPING, operator, values.toList())

    private fun all(vararg rules: SmartRule) = SmartRule.Group(SmartRule.Mode.ALL, rules.toList())

    private fun any(vararg rules: SmartRule) = SmartRule.Group(SmartRule.Mode.ANY, rules.toList())

    private fun check(rule: SmartRule.Group, vararg expected: Int) =
        assertEquals(expected.toList(), matcher.filter(items, rule).map { it.id })

    @Test
    fun is_matchesAnyValueWithoutCase() {
        check(all(genre(SmartOperator.IS, "rock")), 1, 2)
        check(all(genre(SmartOperator.IS, "ROCK", "synth-pop")), 1, 2, 3)
    }

    @Test
    fun isNot_matchesNoneAndIncludesUntagged() {
        check(all(genre(SmartOperator.IS_NOT, "Rock")), 3, 4, 5)
        check(all(genre(SmartOperator.IS_NOT, "Rock", "Synth-pop")), 4, 5)
    }

    @Test
    fun text_matchesParts() {
        check(all(genre(SmartOperator.CONTAINS, "pop")), 2, 3)
        check(all(genre(SmartOperator.NOT_CONTAINS, "pop")), 1, 4, 5)
        check(all(genre(SmartOperator.STARTS_WITH, "pop")), 2)
        check(all(genre(SmartOperator.NOT_STARTS_WITH, "pop")), 1, 3, 4, 5)
    }

    @Test
    fun missing_matchesUntagged() {
        check(all(genre(SmartOperator.IS_MISSING)), 4)
        check(all(grouping(SmartOperator.IS_PRESENT)), 2, 3, 5)
    }

    @Test
    fun accents_areDistinct() {
        check(all(genre(SmartOperator.IS, "énka")), 5)
        check(all(genre(SmartOperator.IS, "Enka")))
        // The same letter, written as E with a separate accent.
        check(all(genre(SmartOperator.IS, "E\u0301nka")), 5)
    }

    @Test
    fun letterPairs_followMediaMonkey() {
        fun matches(operator: SmartOperator, tag: String, value: String) =
            SmartMatcher<String> { item, _ -> listOf(item) }
                .filter(listOf(tag), all(genre(operator, value)))
                .isNotEmpty()
        assertEquals(true, matches(SmartOperator.IS, "Straße", "STRASSE"))
        assertEquals(false, matches(SmartOperator.CONTAINS, "Straße", "strasse"))
        assertEquals(false, matches(SmartOperator.STARTS_WITH, "Straße", "strass"))
        assertEquals(true, matches(SmartOperator.IS, "Æon", "aeon"))
        assertEquals(false, matches(SmartOperator.CONTAINS, "Æon", "aeon"))
        assertEquals(true, matches(SmartOperator.STARTS_WITH, "Æon", "ae"))
        assertEquals(false, matches(SmartOperator.IS, "Ø", "o"))
    }

    @Test
    fun groups_nest() {
        val rock = genre(SmartOperator.IS, "Rock")
        val live = grouping(SmartOperator.CONTAINS, "live")
        check(all(rock, live), 2)
        check(any(rock, live), 1, 2, 3)
        check(all(any(rock, live), grouping(SmartOperator.IS_PRESENT)), 2, 3)
    }

    @Test
    fun rulesWithoutEffect_areIgnored() {
        val rock = genre(SmartOperator.IS, "Rock")
        val off = genre(SmartOperator.IS, "Énka").copy(disabled = true)
        check(all(rock, off), 1, 2)
        check(any(rock, off, all()), 1, 2)
        check(all(rock, all(off)), 1, 2)
        check(all())
        check(all(off))
        check(all(rock).copy(disabled = true))
    }

    @Test
    fun fold_keepsWidthDistinct() {
        assertEquals(SmartText.fold(" Jazz "), SmartText.fold("JAZZ"))
        assertNotEquals(SmartText.fold("ｱﾆﾒ"), SmartText.fold("アニメ"))
    }

    @Test
    fun changed_editsByPath() {
        val rock = genre(SmartOperator.IS, "Rock")
        val pop = genre(SmartOperator.IS, "Pop")
        val rules = all(rock, any(pop, rock))
        assertEquals(all(rock, any(rock)), rules.changed(listOf(1, 0)) { null })
        assertEquals(all(pop, any(pop, rock)), rules.changed(listOf(0)) { pop })
        assertEquals(rules, rules.changed(listOf(7)) { null })
    }
}
