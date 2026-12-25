/*
 * Copyright (c) 2026 Auxio Project
 * SmartRule.kt is part of Auxio.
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

/** The rules of a [SmartPlaylist], as a tree of [Group]s and [Condition]s. */
sealed interface SmartRule {
    /** Whether this rule is turned off. It is kept, but has no effect. */
    val disabled: Boolean

    /** Get a copy of this rule that is turned on or off. */
    fun withDisabled(disabled: Boolean): SmartRule

    /**
     * Combines other rules.
     *
     * @param mode How the [rules] are combined.
     * @param rules The rules to combine. A group without any rules in effect has no effect itself.
     */
    data class Group(
        val mode: Mode,
        val rules: List<SmartRule> = listOf(),
        override val disabled: Boolean = false,
    ) : SmartRule {
        /** Whether there is at least one [Condition] in effect in this group. */
        val hasEffect: Boolean
            get() =
                !disabled &&
                    rules.any {
                        when (it) {
                            is Group -> it.hasEffect
                            is Condition -> !it.disabled
                        }
                    }

        override fun withDisabled(disabled: Boolean) = copy(disabled = disabled)
    }

    /**
     * Compares one tag of a song.
     *
     * @param field The tag to compare.
     * @param operator How to compare it.
     * @param values What to compare it with. Any of them has to match, and for a negated [operator]
     *   none of them may. Empty if the [operator] needs no values.
     */
    data class Condition(
        val field: SmartField,
        val operator: SmartOperator,
        val values: List<String> = listOf(),
        override val disabled: Boolean = false,
    ) : SmartRule {
        override fun withDisabled(disabled: Boolean) = copy(disabled = disabled)
    }

    /**
     * How the rules of a [Group] are combined.
     *
     * @param key The name used in saved rules. Must never change.
     */
    enum class Mode(val key: String) {
        ALL("all"),
        ANY("any"),
    }
}

/**
 * Get a copy of this rule in which the rule at [path] is replaced with the result of [transform],
 * or removed if that is null.
 *
 * @param path The index in this group, then the index in the group found there, and so on.
 */
fun SmartRule.changed(path: List<Int>, transform: (SmartRule) -> SmartRule?): SmartRule? {
    if (path.isEmpty()) return transform(this)
    val group = this as? SmartRule.Group ?: return this
    return group.copy(
        rules =
            group.rules.mapIndexedNotNull { index, rule ->
                if (index == path.first()) rule.changed(path.drop(1), transform) else rule
            },
    )
}

/**
 * A tag that a [SmartRule.Condition] can compare.
 *
 * @param key The name used in saved rules. Must never change.
 */
enum class SmartField(val key: String) {
    GENRE("genre"),
    GROUPING("grouping"),
}

/**
 * How a [SmartRule.Condition] compares a tag.
 *
 * @param key The name used in saved rules. Must never change.
 * @param input What the user enters for it.
 */
enum class SmartOperator(val key: String, val input: Input) {
    IS("is", Input.PICK),
    IS_NOT("isNot", Input.PICK),
    CONTAINS("contains", Input.TEXT),
    NOT_CONTAINS("notContains", Input.TEXT),
    STARTS_WITH("startsWith", Input.TEXT),
    NOT_STARTS_WITH("notStartsWith", Input.TEXT),
    IS_MISSING("isMissing", Input.NONE),
    IS_PRESENT("isPresent", Input.NONE);

    /** What the user enters for a [SmartOperator]. */
    enum class Input {
        /** Values of the library, picked from a list. */
        PICK,
        /** A piece of text. */
        TEXT,
        /** Nothing. */
        NONE,
    }
}
