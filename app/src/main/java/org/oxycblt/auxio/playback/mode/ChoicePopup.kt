/*
 * Copyright (c) 2026 Auxio Project
 * ChoicePopup.kt is part of Auxio.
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
 
package org.oxycblt.auxio.playback.mode

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.appcompat.widget.ListPopupWindow
import org.oxycblt.auxio.R
import org.oxycblt.auxio.util.getDimenPixels

/**
 * One choice of a popup opened with [showChoices].
 *
 * @param title The text of the choice.
 * @param isActive Whether this is the current choice.
 * @param onPick Called when the choice is picked.
 */
class Choice(@StringRes val title: Int, val isActive: Boolean, val onPick: () -> Unit)

/**
 * Show a list of choices above this view, of which one can be active. A normal popup menu would
 * open above or below depending on how many items it has.
 */
fun View.showChoices(choices: List<Choice>) {
    val popup = ListPopupWindow(context)
    val adapter = ChoiceAdapter(context, choices)
    val padding = Rect().also { popup.background?.getPadding(it) }
    val rowHeight = context.getDimenPixels(R.dimen.size_touchable_small)
    val spaceAbove = IntArray(2).also(::getLocationInWindow)[1] - rootView.paddingTop
    val popupHeight =
        (choices.size * rowHeight + padding.top + padding.bottom).coerceAtMost(spaceAbove)
    popup.apply {
        anchorView = this@showChoices
        isModal = true
        setAdapter(adapter)
        setContentWidth(adapter.measureWidth())
        height = popupHeight
        verticalOffset = -(this@showChoices.height + popupHeight)
        setOnItemClickListener { _, _, position, _ ->
            dismiss()
            choices[position].onPick()
        }
        show()
    }
}

private class ChoiceAdapter(context: Context, private val choices: List<Choice>) :
    ArrayAdapter<String>(
        context,
        R.layout.item_choice,
        choices.map { context.getString(it.title) },
    ) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        super.getView(position, convertView, parent).also {
            (it as CheckedTextView).isChecked = choices[position].isActive
        }

    fun measureWidth(): Int {
        val parent = FrameLayout(context)
        return choices.indices.maxOf { position ->
            getView(position, null, parent)
                .apply { measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED) }
                .measuredWidth
        }
    }
}
