/*
 * Copyright (c) 2026 Auxio Project
 * SmartMatcher.kt is part of Auxio.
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

import java.text.Normalizer

/**
 * Finds the items that match a [SmartRule].
 *
 * @param tagsOf Get the values that an item has in a [SmartField]. Empty if it has none.
 */
class SmartMatcher<T>(private val tagsOf: (T, SmartField) -> List<String>) {
    /**
     * Get the items that match a rule, in the order given.
     *
     * @param items The items to check.
     * @param rule The rule to check them against. If it has no effect, no item matches.
     */
    fun filter(items: Collection<T>, rule: SmartRule.Group): List<T> {
        val test = compile(rule) ?: return listOf()
        return items.filter(test)
    }

    /** Turn a [rule] into a check for one item, or null if the rule has no effect. */
    private fun compile(rule: SmartRule): ((T) -> Boolean)? {
        if (rule.disabled) return null
        return when (rule) {
            is SmartRule.Condition -> compile(rule)
            is SmartRule.Group -> {
                val tests = rule.rules.mapNotNull(::compile)
                when {
                    tests.isEmpty() -> null
                    rule.mode == SmartRule.Mode.ALL -> { item ->
                        tests.all { it(item) }
                    }
                    else -> { item ->
                        tests.any { it(item) }
                    }
                }
            }
        }
    }

    private fun compile(condition: SmartRule.Condition): (T) -> Boolean {
        val field = condition.field
        val values = condition.values.map(SmartText::fold)
        fun anyTag(matches: (tag: String, value: String) -> Boolean): (T) -> Boolean {
            // Songs share a small number of tags, so each tag is only compared once.
            val known = HashMap<String, Boolean>()
            return { item ->
                tagsOf(item, field).any { tag ->
                    known.getOrPut(tag) {
                        val folded = SmartText.fold(tag)
                        values.any { matches(folded, it) }
                    }
                }
            }
        }
        val equal = { tag: String, value: String -> tag == value }
        val contains = { tag: String, value: String -> tag.contains(value) }
        val startsWith = { tag: String, value: String -> tag.startsWith(value) }
        return when (condition.operator) {
            SmartOperator.IS -> anyTag(equal)
            SmartOperator.IS_NOT -> not(anyTag(equal))
            SmartOperator.CONTAINS -> anyTag(contains)
            SmartOperator.NOT_CONTAINS -> not(anyTag(contains))
            SmartOperator.STARTS_WITH -> anyTag(startsWith)
            SmartOperator.NOT_STARTS_WITH -> not(anyTag(startsWith))
            SmartOperator.IS_MISSING -> { item ->
                tagsOf(item, field).isEmpty()
            }
            SmartOperator.IS_PRESENT -> { item ->
                tagsOf(item, field).isNotEmpty()
            }
        }
    }

    private fun not(test: (T) -> Boolean): (T) -> Boolean = { !test(it) }
}

/**
 * The text rules of smart playlists. They follow MediaMonkey 4, which compares text with the
 * Windows function CompareStringW: upper and lower case are the same, letters with and without
 * accents are not.
 */
object SmartText {
    /** Bring [text] into a form in which two texts that count as the same are equal. */
    fun fold(text: String): String {
        val composed = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        return buildString(composed.length) {
            // Some letters only match in upper case and others only in lower case, so do both.
            composed.forEach { append(it.uppercaseChar().lowercaseChar()) }
        }
    }
}
