/*
 * Copyright (c) 2026 Auxio Project
 * SmartEditorFragment.kt is part of Auxio.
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

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.updatePadding
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.transition.MaterialSharedAxis
import dagger.hilt.android.AndroidEntryPoint
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.FragmentSmartEditorBinding
import org.oxycblt.auxio.ui.ViewBindingFragment
import org.oxycblt.auxio.util.collect
import org.oxycblt.auxio.util.collectImmediately
import org.oxycblt.auxio.util.getPlural
import org.oxycblt.auxio.util.showToast
import org.oxycblt.auxio.util.systemBarInsetsCompat

/** Edits the name and the rules of a smart playlist, or creates a new one. */
@AndroidEntryPoint
class SmartEditorFragment :
    ViewBindingFragment<FragmentSmartEditorBinding>(), SmartRuleAdapter.Listener {
    private val args: SmartEditorFragmentArgs by navArgs()
    private val editorModel: SmartEditorViewModel by viewModels()
    private val smartModel: SmartPlaylistViewModel by activityViewModels()
    private val ruleAdapter = SmartRuleAdapter(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterTransition = MaterialSharedAxis(MaterialSharedAxis.X, true)
        returnTransition = MaterialSharedAxis(MaterialSharedAxis.X, false)
    }

    override fun onCreateBinding(inflater: LayoutInflater) =
        FragmentSmartEditorBinding.inflate(inflater)

    override fun onBindingCreated(
        binding: FragmentSmartEditorBinding,
        savedInstanceState: Bundle?,
    ) {
        super.onBindingCreated(binding, savedInstanceState)
        if (!editorModel.start(args.playlistUid)) {
            requireContext().showToast(R.string.err_smart_rules_unreadable)
            findNavController().navigateUp()
            return
        }

        binding.smartToolbar.apply {
            title =
                getString(
                    if (args.playlistUid == null) R.string.lbl_new_smart_playlist
                    else R.string.lbl_edit_rules,
                )
            setNavigationOnClickListener { close() }
            setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.action_save) save()
                item.itemId == R.id.action_save
            }
        }
        binding.smartName.setText(editorModel.name)
        binding.smartName.addTextChangedListener {
            editorModel.name = it?.toString().orEmpty()
            requireBinding().smartNameLayout.error = null
            smartModel.setEditorHasChanges(editorModel.hasChanges())
        }
        binding.smartRules.adapter = ruleAdapter
        binding.smartRules.setOnApplyWindowInsetsListener { view, insets ->
            view.updatePadding(bottom = insets.systemBarInsetsCompat.bottom)
            insets
        }

        collectImmediately(editorModel.rules) {
            ruleAdapter.update(it.toRows())
            smartModel.setEditorHasChanges(editorModel.hasChanges())
        }
        // The back button is handled together with the playback panel, which goes first.
        collect(smartModel.closeRequest.flow) {
            if (it != null) {
                smartModel.closeRequest.consume()
                close()
            }
        }
        collectImmediately(editorModel.songCount, editorModel.rules, ::updateCount)
        collectImmediately(editorModel.isSaving) {
            requireBinding().smartToolbar.menu.findItem(R.id.action_save).isEnabled = !it
        }
        collect(editorModel.saveResult.flow, ::handleSaveResult)
    }

    override fun onDestroyBinding(binding: FragmentSmartEditorBinding) {
        super.onDestroyBinding(binding)
        binding.smartRules.adapter = null
        smartModel.setEditorHasChanges(false)
    }

    override fun onOpenRule(row: SmartRow.Rule) {
        when (row.rule) {
            is SmartRule.Group -> editorModel.toggleMode(row.path)
            is SmartRule.Condition -> {
                editorModel.startEditing(row.path)
                showConditionDialog()
            }
        }
    }

    override fun onOpenRuleMenu(row: SmartRow.Rule, anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(
                0,
                MENU_TOGGLE,
                0,
                if (row.rule.disabled) R.string.lbl_smart_turn_on else R.string.lbl_smart_turn_off,
            )
            menu.add(0, MENU_DELETE, 1, R.string.lbl_delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    MENU_TOGGLE -> editorModel.toggleDisabled(row.path)
                    MENU_DELETE -> editorModel.remove(row.path)
                }
                true
            }
            show()
        }
    }

    override fun onAddCondition(row: SmartRow.Add) {
        editorModel.startAdding(row.path)
        showConditionDialog()
    }

    override fun onAddGroup(row: SmartRow.Add) {
        editorModel.addGroup(row.path)
    }

    private fun showConditionDialog() {
        if (childFragmentManager.findFragmentByTag(SmartConditionDialog.TAG) == null) {
            SmartConditionDialog().show(childFragmentManager, SmartConditionDialog.TAG)
        }
    }

    private fun updateCount(count: Int?, rules: SmartRule.Group) {
        requireBinding().smartCount.text =
            when {
                !rules.hasEffect -> getString(R.string.lng_smart_no_rules)
                count == null -> ""
                count == 0 -> getString(R.string.def_song_count)
                else -> requireContext().getPlural(R.plurals.fmt_song_count, count)
            }
    }

    private fun save() {
        val binding = requireBinding()
        when {
            editorModel.name.isBlank() ->
                binding.smartNameLayout.error = getString(R.string.err_smart_no_name)
            editorModel.isNameTaken() ->
                binding.smartNameLayout.error = getString(R.string.err_smart_name_taken)
            !editorModel.canSave() -> requireContext().showToast(R.string.lng_smart_no_rules)
            else -> editorModel.save()
        }
    }

    private fun handleSaveResult(isSaved: Boolean?) {
        if (isSaved == null) return
        editorModel.saveResult.consume()
        if (!isSaved) {
            requireContext().showToast(R.string.err_smart_not_saved)
            return
        }
        requireContext().showToast(R.string.lng_smart_saved)
        smartModel.setEditorHasChanges(editorModel.hasChanges())
        // Saving can take a moment, so there may be new changes by now.
        if (!editorModel.hasChanges()) findNavController().navigateUp()
    }

    private fun close() {
        // The editor closes by itself once that is done.
        if (editorModel.isSaving.value) return
        if (!editorModel.hasChanges()) {
            findNavController().navigateUp()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.lbl_discard_changes)
            .setPositiveButton(R.string.lbl_discard) { _, _ -> findNavController().navigateUp() }
            .setNegativeButton(R.string.lbl_cancel, null)
            .show()
    }

    private companion object {
        const val MENU_TOGGLE = 1
        const val MENU_DELETE = 2
    }
}
