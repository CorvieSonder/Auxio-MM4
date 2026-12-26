/*
 * Copyright (c) 2026 Auxio Project
 * SongDeleter.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.delete

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.R
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.util.showToast
import org.oxycblt.musikr.Song
import timber.log.Timber as L

/**
 * Deletes the files of songs. This is not tied to the dialog that starts it, so that a deletion is
 * always finished and followed by a refresh of the library, even if the dialog is gone.
 */
@Singleton
class SongDeleter
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var runs = 0

    /** What this is currently doing. */
    val state: StateFlow<State>
        field = MutableStateFlow<State>(State.Idle(runs))

    /**
     * Delete the files of songs. Does nothing if other files are being deleted.
     *
     * @param songs The [Song]s to delete.
     * @return Whether the deletion was started.
     */
    fun delete(songs: List<Song>): Boolean {
        if (state.value is State.Deleting) {
            return false
        }
        val (documents, media) =
            songs
                .map { it.uri }
                .distinct()
                .partition { DocumentsContract.isDocumentUri(context, it) }
        L.d("Deleting ${documents.size} documents and ${media.size} media files")
        state.value = State.Deleting
        scope.launch {
            // From Android 11 on, the system deletes the files it manages after asking the user.
            val askSystem = media.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            val failed =
                withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    documents.count { !deleteDocument(resolver, it) } +
                        if (askSystem) 0 else media.count { !deleteMedia(resolver, it) }
                }
            if (failed > 0) {
                context.showToast(R.string.err_delete_failed)
            }
            if (askSystem) {
                if (documents.isNotEmpty()) {
                    // The question may never be answered.
                    musicRepository.requestIndex(true)
                }
                state.value = State.NeedsConsent(media)
            } else {
                finish()
            }
        }
        return true
    }

    /** Call when the user is being asked for the consent of [State.NeedsConsent]. */
    fun onConsentRequested() {
        state.value = State.AwaitingConsent
    }

    /** Call when the user has answered, or could not be asked. */
    fun finish() {
        // The deleted songs leave the library, queue and playlists with the next load.
        musicRepository.requestIndex(true)
        state.value = State.Idle(++runs)
    }

    private fun deleteDocument(resolver: ContentResolver, uri: Uri) =
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: Exception) {
            L.e("Unable to delete $uri: $e")
            false
        }

    private fun deleteMedia(resolver: ContentResolver, uri: Uri) =
        try {
            resolver.delete(uri, null, null) > 0
        } catch (e: Exception) {
            L.e("Unable to delete $uri: $e")
            false
        }

    /** The state of a deletion. */
    sealed interface State {
        /**
         * Nothing is being deleted.
         *
         * @param runs How many deletions were finished, so that the end of a very short one is
         *   noticed too.
         */
        data class Idle(val runs: Int) : State

        /** Files are being deleted. */
        data object Deleting : State

        /**
         * The user has to be asked before the system deletes files.
         *
         * @param uris The files to ask for.
         */
        data class NeedsConsent(val uris: List<Uri>) : State

        /** The user is being asked. */
        data object AwaitingConsent : State
    }
}
