/*
 * Copyright (c) 2026 Auxio Project
 * LastPageViewModel.kt is part of Auxio.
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
 
package org.oxycblt.auxio.home.reopen

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.oxycblt.auxio.music.MusicRepository
import timber.log.Timber as L

/** A [ViewModel] that decides when the page from before a restart can be opened again. */
@HiltViewModel
class LastPageViewModel
@Inject
constructor(private val store: LastPageStore, private val musicRepository: MusicRepository) :
    ViewModel(), MusicRepository.UpdateListener {
    // The page from before the restart, until the library has loaded.
    private var waiting: LastPage? = store.page

    /** The page to open now, or null if there is none. */
    val reopen: StateFlow<LastPage?>
        field = MutableStateFlow<LastPage?>(null)

    init {
        musicRepository.addUpdateListener(this)
    }

    override fun onCleared() {
        musicRepository.removeUpdateListener(this)
    }

    override fun onMusicChanges(changes: MusicRepository.Changes) {
        val page = waiting ?: return
        if (musicRepository.library == null) return
        waiting = null
        if (musicRepository.find(page.uid) != null) {
            L.d("Library loaded, reopening $page")
            reopen.value = page
        } else {
            L.d("$page is not in the library anymore")
        }
    }

    /** Mark the page in [reopen] as handled. */
    fun finishReopen() {
        reopen.value = null
    }

    /**
     * Remember what page is open.
     *
     * @param page The open page, or null if it cannot be opened again.
     */
    fun remember(page: LastPage?) {
        // Pages that Android restores close themselves again if the library has not loaded yet.
        // That must not replace the page that is about to be opened.
        if (waiting != null || reopen.value != null) return
        store.page = page
    }
}
