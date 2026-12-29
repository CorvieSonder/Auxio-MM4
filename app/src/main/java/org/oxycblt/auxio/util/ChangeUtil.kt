/*
 * Copyright (c) 2026 Auxio Project
 * ChangeUtil.kt is part of Auxio.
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
 
package org.oxycblt.auxio.util

import androidx.fragment.app.Fragment
import kotlinx.coroutines.flow.StateFlow

/**
 * Run [block] in a lifecycle-aware manner whenever a counter of changes goes up. Unlike [collect],
 * there is no initializing call. Changes made while the [Fragment] was stopped lead to one call
 * once it is started again.
 *
 * @param changes The counter to observe.
 * @param block The code to run after a change.
 */
fun Fragment.collectChanges(changes: StateFlow<Int>, block: () -> Unit) {
    var seen = changes.value
    collect(changes) {
        if (it != seen) {
            seen = it
            block()
        }
    }
}
