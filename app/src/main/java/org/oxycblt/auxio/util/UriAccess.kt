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
import org.oxycblt.auxio.music.MusicSettingsImpl
import timber.log.Timber as L

/** What the jobs running in [withUriAccess] use. */
private val uses = SharedUse<Uri>()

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
    uses.start(uri) { takeAccess(uri) }
    return try {
        block()
    } finally {
        uses.end(uri) { releaseAccess(uri, it) }
    }
}

/** Make the access to [uri] a lasting one. Returns the permissions that were not lasting before. */
private fun Context.takeAccess(uri: Uri): Int {
    val held = contentResolver.persistedUriPermissions.find { it.uri == uri }
    var added = 0
    if (held?.isReadPermission != true) added = added or Intent.FLAG_GRANT_READ_URI_PERMISSION
    if (held?.isWritePermission != true) added = added or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    if (added == 0) return 0
    return try {
        contentResolver.takePersistableUriPermission(uri, added)
        added
    } catch (e: SecurityException) {
        // Not every storage app offers this. It still works while the screen is open.
        L.w("Unable to keep access to $uri: $e")
        0
    }
}

/** Give back the permissions [added] by [takeAccess]. */
private fun Context.releaseAccess(uri: Uri, added: Int) {
    // It may have become a music folder in the meantime, which relies on this access.
    if (MusicSettingsImpl(this).safQuery.source.any { it.uri == uri }) return
    try {
        contentResolver.releasePersistableUriPermission(uri, added)
    } catch (e: SecurityException) {
        L.w("Unable to give back access to $uri: $e")
    }
}
