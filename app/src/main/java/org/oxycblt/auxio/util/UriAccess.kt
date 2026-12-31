/*
 * Copyright (c) 2026 Auxio Project
 * UriAccess.kt is part of Auxio.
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

import android.content.Context
import android.content.Intent
import android.net.Uri
import timber.log.Timber as L

/**
 * Run [block], which reads or writes the file or folder at [uri] that the user picked, and keep
 * access to it until then.
 *
 * Android takes the access away once the screen that got the [Uri] is closed. Work in the
 * [AppScope] goes on after that, and would leave files half written. So the access is made a
 * lasting one while [block] runs. What the app was already allowed to keep, such as a music folder,
 * stays.
 */
suspend fun <T> Context.withUriAccess(uri: Uri, block: suspend () -> T): T {
    val held = contentResolver.persistedUriPermissions.find { it.uri == uri }
    var added = 0
    if (held?.isReadPermission != true) added = added or Intent.FLAG_GRANT_READ_URI_PERMISSION
    if (held?.isWritePermission != true) added = added or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    if (added == 0) return block()
    try {
        contentResolver.takePersistableUriPermission(uri, added)
    } catch (e: SecurityException) {
        // Not every storage app offers this. It still works while the screen is open.
        L.w("Unable to keep access to $uri: $e")
        return block()
    }
    return try {
        block()
    } finally {
        try {
            contentResolver.releasePersistableUriPermission(uri, added)
        } catch (e: SecurityException) {
            L.w("Unable to give back access to $uri: $e")
        }
    }
}
