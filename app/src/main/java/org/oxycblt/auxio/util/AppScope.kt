/*
 * Copyright (c) 2026 Auxio Project
 * AppScope.kt is part of Auxio.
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

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import timber.log.Timber as L

/**
 * A scope for work that has to finish even if the screen that started it is closed, such as changes
 * that consist of several steps. Runs on [Dispatchers.IO] unless told otherwise.
 *
 * The scope of a view model ends with its screen, while playback can keep the app running. This one
 * only ends with the app itself. An exception is logged and does not affect other work.
 */
val AppScope: CoroutineScope =
    CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CoroutineExceptionHandler { _, e ->
                L.e("Unable to finish work outside of a screen")
                L.e(e.stackTraceToString())
            },
    )
