/*
 * Copyright (c) 2026 Auxio Project
 * TagMatcher.kt is part of Auxio.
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
 
package org.oxycblt.auxio.search

/** How several picked tags are combined when matching an item. */
enum class TagMatchMode {
    /** The item must have every picked tag (AND). */
    ALL,
    /** The item must have at least one of the picked tags (OR). */
    ANY,
}

/**
 * Keep only the items whose tags match the picked ones.
 *
 * @param picked The picked tags. If empty, no item matches.
 * @param mode How to combine the picked tags.
 * @param tagsOf Get the tags of an item, in the same form as [picked].
 */
inline fun <T, K> Collection<T>.filterByTags(
    picked: Set<K>,
    mode: TagMatchMode,
    tagsOf: (T) -> Collection<K>,
): List<T> {
    if (picked.isEmpty()) return emptyList()
    return filter { item ->
        val tags = tagsOf(item)
        when (mode) {
            TagMatchMode.ALL -> tags.containsAll(picked)
            TagMatchMode.ANY -> tags.any { it in picked }
        }
    }
}
