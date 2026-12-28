/*
 * Copyright (c) 2026 Auxio Project
 * QuestionUtil.kt is part of Auxio.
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

import android.app.Dialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.StateFlow

/**
 * Show a dialog for as long as [question] holds a value. As the question is kept outside of the
 * dialog, it is asked again after the screen was rotated.
 *
 * @param question The question. It has to be set to null once it was answered or cancelled, which
 *   includes [Dialog.setOnCancelListener].
 * @param show Show the dialog for a question.
 */
fun <T : Any> Fragment.collectQuestion(question: StateFlow<T?>, show: (T) -> Dialog) {
    var shown: T? = null
    var dialog: Dialog? = null
    viewLifecycleOwner.lifecycle.addObserver(
        object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                // This does not count as cancelling.
                dialog?.dismiss()
            }
        },
    )
    collect(question) {
        // The same question arrives again each time the app comes back to the foreground.
        if (it !== shown) {
            dialog?.dismiss()
            shown = it
            dialog = it?.let(show)
        }
    }
}
