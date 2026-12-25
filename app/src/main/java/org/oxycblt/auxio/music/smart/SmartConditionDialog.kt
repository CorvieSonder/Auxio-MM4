/*
 * Copyright (c) 2026 Auxio Project
 * SmartConditionDialog.kt is part of Auxio.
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

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.RecyclerView
import dagger.hilt.android.AndroidEntryPoint
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.DialogSmartConditionBinding
import org.oxycblt.auxio.databinding.ItemSmartValueBinding
import org.oxycblt.auxio.ui.ViewBindingMaterialDialogFragment
import org.oxycblt.auxio.util.context
import org.oxycblt.auxio.util.getPlural
import org.oxycblt.auxio.util.inflater

/** Edits one condition of a smart playlist. Must be a child of [SmartEditorFragment]. */
@AndroidEntryPoint
class SmartConditionDialog : ViewBindingMaterialDialogFragment<DialogSmartConditionBinding>() {
    private val editorModel: SmartEditorViewModel by viewModels({ requireParentFragment() })
    private var field = SmartField.GENRE
    private var operator = SmartOperator.IS
    private val picked = mutableSetOf<String>()
    private var text = ""
    private var values = listOf<SmartValue>()
    private val valueAdapter = ValueAdapter(picked, ::pick)

    override fun onConfigDialog(builder: AlertDialog.Builder) {
        builder
            .setTitle(R.string.lbl_smart_condition)
            .setPositiveButton(R.string.lbl_ok) { _, _ ->
                getCondition()?.let(editorModel::finishEditing)
            }
            .setNegativeButton(R.string.lbl_cancel, null)
    }

    override fun onCreateBinding(inflater: LayoutInflater) =
        DialogSmartConditionBinding.inflate(inflater)

    override fun onBindingCreated(
        binding: DialogSmartConditionBinding,
        savedInstanceState: Bundle?,
    ) {
        super.onBindingCreated(binding, savedInstanceState)
        restore(savedInstanceState)
        loadValues()

        binding.smartField.setOnClickListener { button ->
            showChoices(button, SmartField.entries.map { getString(it.nameRes) }) {
                if (field != SmartField.entries[it]) {
                    field = SmartField.entries[it]
                    picked.clear()
                    loadValues()
                    update()
                }
            }
        }
        binding.smartOperator.setOnClickListener { button ->
            showChoices(button, SmartOperator.entries.map { getString(it.nameRes) }) {
                operator = SmartOperator.entries[it]
                update()
            }
        }
        binding.smartValue.setText(text)
        binding.smartValue.addTextChangedListener {
            text = it?.toString().orEmpty()
            update()
        }
        binding.smartValues.adapter = valueAdapter
        update()
    }

    override fun onStart() {
        super.onStart()
        // The buttons only exist once the dialog is shown.
        update()
    }

    override fun onDestroyBinding(binding: DialogSmartConditionBinding) {
        super.onDestroyBinding(binding)
        binding.smartValues.adapter = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_FIELD, field.key)
        outState.putString(KEY_OPERATOR, operator.key)
        outState.putString(KEY_TEXT, text)
        outState.putStringArrayList(KEY_PICKED, ArrayList(picked))
    }

    private fun restore(savedInstanceState: Bundle?) {
        picked.clear()
        if (savedInstanceState != null) {
            field = SmartField.entries.first { it.key == savedInstanceState.getString(KEY_FIELD) }
            operator =
                SmartOperator.entries.first { it.key == savedInstanceState.getString(KEY_OPERATOR) }
            text = savedInstanceState.getString(KEY_TEXT).orEmpty()
            picked.addAll(savedInstanceState.getStringArrayList(KEY_PICKED).orEmpty())
            return
        }
        val condition = editorModel.editing?.condition ?: return
        field = condition.field
        operator = condition.operator
        when (operator.input) {
            SmartOperator.Input.PICK -> picked.addAll(condition.values)
            SmartOperator.Input.TEXT -> text = condition.values.first()
            SmartOperator.Input.NONE -> {}
        }
    }

    private fun loadValues() {
        val library = editorModel.valuesOf(field)
        val byText = library.associateBy { SmartText.fold(it.name) }
        // Values can be written differently in the rules, and can be gone from the library.
        val known = picked.map { byText[SmartText.fold(it)] ?: SmartValue(it, 0) }
        picked.clear()
        known.mapTo(picked) { it.name }
        values = known.filter { it.count == 0 } + library
    }

    private fun pick(value: SmartValue, isPicked: Boolean) {
        if (isPicked) picked.add(value.name) else picked.remove(value.name)
        updateResult()
    }

    private fun showChoices(anchor: android.view.View, names: List<String>, onPick: (Int) -> Unit) {
        PopupMenu(requireContext(), anchor).apply {
            names.forEachIndexed { index, name -> menu.add(0, index, index, name) }
            setOnMenuItemClickListener {
                onPick(it.itemId)
                true
            }
            show()
        }
    }

    private fun update() {
        val binding = binding ?: return
        binding.smartField.text = getString(field.nameRes)
        binding.smartOperator.text = getString(operator.nameRes)
        val input = operator.input
        binding.smartValueLayout.isVisible = input != SmartOperator.Input.NONE
        binding.smartValueLayout.hint =
            getString(
                if (input == SmartOperator.Input.TEXT) R.string.lbl_smart_text
                else R.string.lbl_search,
            )
        binding.smartValues.isVisible = input != SmartOperator.Input.NONE
        val shown =
            if (text.isBlank()) {
                values
            } else {
                val folded = SmartText.fold(text)
                values.filter {
                    val name = SmartText.fold(it.name)
                    if (
                        operator == SmartOperator.STARTS_WITH ||
                            operator == SmartOperator.NOT_STARTS_WITH
                    ) {
                        name.startsWith(folded)
                    } else {
                        name.contains(folded)
                    }
                }
            }
        // Always last, so that it does not move when values are searched.
        val missing =
            if (input == SmartOperator.Input.PICK) {
                SmartValue(
                    getString(R.string.lbl_smart_missing),
                    editorModel.countOf(SmartRule.Condition(field, SmartOperator.IS_MISSING)),
                )
            } else {
                null
            }
        valueAdapter.update(shown, input == SmartOperator.Input.PICK, missing) {
            // Songs without a value have an operator of their own.
            operator =
                if (operator == SmartOperator.IS) SmartOperator.IS_MISSING
                else SmartOperator.IS_PRESENT
            update()
        }
        updateResult()
    }

    private fun updateResult() {
        val condition = getCondition()
        val count = condition?.let(editorModel::countOf)
        requireBinding().smartConditionCount.text =
            when (count) {
                null -> ""
                0 -> getString(R.string.def_song_count)
                else -> requireContext().getPlural(R.plurals.fmt_song_count, count)
            }
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled =
            condition != null
    }

    /** Get the condition as it was entered, or null if a value is still needed. */
    private fun getCondition(): SmartRule.Condition? {
        val entered =
            when (operator.input) {
                SmartOperator.Input.PICK -> picked.toList()
                SmartOperator.Input.TEXT -> listOf(text.trim()).filter { it.isNotEmpty() }
                SmartOperator.Input.NONE -> return SmartRule.Condition(field, operator)
            }
        return if (entered.isEmpty()) null else SmartRule.Condition(field, operator, entered)
    }

    /** Shows the values of a tag, as checkboxes or as a plain list. */
    private class ValueAdapter(
        private val picked: Set<String>,
        private val onPick: (SmartValue, Boolean) -> Unit,
    ) : RecyclerView.Adapter<ValueViewHolder>() {
        private var values = listOf<SmartValue>()
        private var isPickable = true
        private var missing: SmartValue? = null
        private var onMissing = {}

        override fun getItemCount() = values.size + if (missing != null) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ValueViewHolder(ItemSmartValueBinding.inflate(parent.context.inflater, parent, false))

        override fun onBindViewHolder(holder: ValueViewHolder, position: Int) {
            val value = values.getOrNull(position)
            if (value != null) {
                holder.bind(value, value.name in picked, isPickable) { onPick(value, it) }
            } else {
                missing?.let { holder.bindMissing(it) { onMissing() } }
            }
        }

        @SuppressLint("NotifyDataSetChanged")
        fun update(
            values: List<SmartValue>,
            isPickable: Boolean,
            missing: SmartValue?,
            onMissing: () -> Unit,
        ) {
            this.values = values
            this.isPickable = isPickable
            this.missing = missing
            this.onMissing = onMissing
            notifyDataSetChanged()
        }
    }

    private class ValueViewHolder(private val binding: ItemSmartValueBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(
            value: SmartValue,
            isPicked: Boolean,
            isPickable: Boolean,
            onPick: (Boolean) -> Unit,
        ) {
            binding.root.apply {
                // Remove the listener of the previous value before changing the checkbox.
                setOnCheckedChangeListener(null)
                text = context.getString(R.string.fmt_smart_value, value.name, value.count)
                contentDescription = null
                isChecked = isPickable && isPicked
                isEnabled = isPickable
                setOnCheckedChangeListener { _, isChecked -> onPick(isChecked) }
            }
        }

        fun bindMissing(value: SmartValue, onPick: () -> Unit) {
            bind(value, isPicked = false, isPickable = true) {
                // Changes the list, which is not allowed while it handles the tap.
                binding.root.post(onPick)
            }
            binding.root.contentDescription =
                binding.context.getString(
                    R.string.fmt_smart_value,
                    binding.context.getString(R.string.lbl_op_is_missing),
                    value.count,
                )
        }
    }

    companion object {
        const val TAG = "SmartConditionDialog"
        private const val KEY_FIELD = "field"
        private const val KEY_OPERATOR = "operator"
        private const val KEY_TEXT = "text"
        private const val KEY_PICKED = "picked"
    }
}
