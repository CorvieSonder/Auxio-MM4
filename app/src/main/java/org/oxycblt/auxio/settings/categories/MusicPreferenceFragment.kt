/*
 * Copyright (c) 2023 Auxio Project
 * MusicPreferenceFragment.kt is part of Auxio.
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
 
package org.oxycblt.auxio.settings.categories

import android.app.Dialog
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.preference.Preference
import coil3.ImageLoader
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.auxio.music.MusicViewModel
import org.oxycblt.auxio.music.smart.SmartPlaylistViewModel
import org.oxycblt.auxio.music.smart.SmartRuleFile
import org.oxycblt.auxio.music.smart.describe
import org.oxycblt.auxio.music.tree.FolderMessage
import org.oxycblt.auxio.music.tree.PlaylistFolderViewModel
import org.oxycblt.auxio.settings.BasePreferenceFragment
import org.oxycblt.auxio.settings.ui.WrappedDialogPreference
import org.oxycblt.auxio.util.collect
import org.oxycblt.auxio.util.collectQuestion
import org.oxycblt.auxio.util.navigateSafe
import timber.log.Timber as L

/**
 * "Content" settings.
 *
 * @author Alexander Capehart (OxygenCobalt)
 */
@AndroidEntryPoint
class MusicPreferenceFragment : BasePreferenceFragment(R.xml.preferences_music) {
    private val musicModel: MusicViewModel by viewModels()
    private val folderModel: PlaylistFolderViewModel by activityViewModels()
    private val smartModel: SmartPlaylistViewModel by activityViewModels()
    @Inject lateinit var imageLoader: ImageLoader
    private val changesFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) folderModel.exportChanges(uri)
        }

    private val smartExportLauncher =
        registerForActivityResult(
            ActivityResultContracts.CreateDocument(SmartRuleFile.MIME_TYPE),
        ) { uri ->
            if (uri != null) smartModel.exportRules(uri)
        }
    // Files from a computer often arrive without a proper type, so allow all of them.
    private val smartImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) smartModel.readRules(uri)
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        collectQuestion(smartModel.importPlan, ::confirmSmartImport)
        collect(smartModel.message.flow, ::showSmartMessage)
        collect(folderModel.message.flow) { message ->
            if (message is FolderMessage.ChangesExported || message is FolderMessage.ExportFailed) {
                folderModel.message.consume()
                val text =
                    if (message is FolderMessage.ChangesExported) {
                        getString(
                            R.string.lng_playlist_changes_exported,
                            message.changed,
                            message.deleted,
                        )
                    } else {
                        getString(R.string.err_export_folder_failed)
                    }
                Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmSmartImport(plan: SmartRuleFile.Plan): Dialog {
        val summary = getString(R.string.lng_smart_import_plan, plan.added.size, plan.replaced.size)
        val skipped =
            if (plan.skipped.isEmpty()) ""
            else {
                "\n\n" +
                    getString(R.string.lng_smart_import_skipped, plan.skipped.joinToString(", "))
            }
        val dialog =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.lbl_smart_import_confirm)
                .setNegativeButton(R.string.lbl_cancel) { _, _ -> smartModel.cancelImport() }
                .setOnCancelListener { smartModel.cancelImport() }
        if (plan.losses.isEmpty()) {
            dialog.setMessage(summary + skipped).setPositiveButton(R.string.lbl_import) { _, _ ->
                smartModel.applyImport(plan)
            }
        } else {
            val losses = plan.losses.joinToString("\n", transform = ::describeLoss)
            dialog
                .setMessage(
                    summary +
                        skipped +
                        "\n\n" +
                        getString(R.string.lng_smart_import_losses) +
                        "\n" +
                        losses,
                )
                .setPositiveButton(R.string.lbl_smart_import_all) { _, _ ->
                    smartModel.applyImport(plan)
                }
                .setNeutralButton(R.string.lbl_smart_import_skip) { _, _ ->
                    smartModel.applyImport(plan.withoutLosses())
                }
        }
        return dialog.show().apply { setCanceledOnTouchOutside(false) }
    }

    private fun describeLoss(loss: SmartRuleFile.Loss): String {
        val conditions =
            loss.conditions.joinToString("; ") {
                val description = requireContext().describe(it)
                if (it.disabled) getString(R.string.fmt_smart_off, description) else description
            }
        return getString(R.string.fmt_smart_import_loss, loss.name, conditions)
    }

    private fun showSmartMessage(message: SmartPlaylistViewModel.Message?) {
        if (message == null) return
        smartModel.message.consume()
        val text =
            when (message) {
                is SmartPlaylistViewModel.Message.Exported ->
                    getString(R.string.lng_smart_exported, message.playlists)
                is SmartPlaylistViewModel.Message.Imported ->
                    getString(R.string.lng_smart_imported, message.playlists)
                is SmartPlaylistViewModel.Message.Failed -> getString(R.string.err_smart_file)
            }
        Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()
    }

    override fun onOpenDialogPreference(preference: WrappedDialogPreference) {
        if (preference.key == getString(R.string.set_key_separators)) {
            L.d("Navigating to separator dialog")
            findNavController().navigateSafe(MusicPreferenceFragmentDirections.separatorsSettings())
        }
    }

    override fun onSetupPreference(preference: Preference) {
        if (preference.key == getString(R.string.set_key_export_playlist_changes)) {
            preference.onPreferenceClickListener = Preference.OnPreferenceClickListener {
                changesFolderLauncher.launch(null)
                true
            }
        }
        if (preference.key == getString(R.string.set_key_smart_export)) {
            preference.onPreferenceClickListener = Preference.OnPreferenceClickListener {
                smartExportLauncher.launch("smart-playlists.json")
                true
            }
        }
        if (preference.key == getString(R.string.set_key_smart_import)) {
            preference.onPreferenceClickListener = Preference.OnPreferenceClickListener {
                smartImportLauncher.launch(arrayOf("*/*"))
                true
            }
        }
        if (preference.key == getString(R.string.set_key_cover_mode)) {
            L.d("Configuring cover mode setting")
            preference.onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, _ ->
                L.d("Cover mode changed, reloading music")
                musicModel.refresh()
                true
            }
        }
        if (preference.key == getString(R.string.set_key_square_covers)) {
            L.d("Configuring square cover setting")
            preference.onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, _ ->
                L.d("Cover mode changed, resetting image memory cache")
                imageLoader.memoryCache?.clear()
                true
            }
        }
        if (preference.key == getString(R.string.set_key_with_hidden)) {
            L.d("Configuring ignore hidden files setting")
            preference.onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, _ ->
                L.d("Ignore hidden files setting changed, reloading music")
                musicModel.refresh()
                true
            }
        }
    }
}
