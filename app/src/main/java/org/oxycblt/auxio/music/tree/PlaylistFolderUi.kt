/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistFolderUi.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.tree

import android.app.Dialog
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.oxycblt.auxio.R
import org.oxycblt.auxio.util.collect
import org.oxycblt.auxio.util.collectQuestion

/**
 * Let this [Fragment] answer folder import requests from [folderModel] with the system folder
 * picker, and show the outcome of folder exports and imports. Call from onBindingCreated.
 */
fun Fragment.setupPlaylistFolders(folderModel: PlaylistFolderViewModel) {
    val launcher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val request = folderModel.pendingImport
            folderModel.pendingImport = null
            if (uri != null && request != null) {
                folderModel.scanFolder(uri, request.parentUid)
            }
        }
    collect(folderModel.importRequest.flow) { request ->
        if (request != null) {
            folderModel.importRequest.consume()
            folderModel.pendingImport = request
            launcher.launch(null)
        }
    }
    collectQuestion(folderModel.question) { showQuestion(folderModel, it) }
    collect(folderModel.message.flow) { message ->
        if (message != null) {
            folderModel.message.consume()
            val context = requireContext()
            val text =
                when (message) {
                    is FolderMessage.Exported ->
                        context.getString(R.string.lng_playlist_folder_exported, message.playlists)
                    is FolderMessage.Imported ->
                        context.getString(
                            R.string.lng_playlist_folder_imported,
                            message.playlists,
                            message.missingSongs,
                        )
                    FolderMessage.ExportFailed ->
                        context.getString(R.string.err_export_folder_failed)
                    FolderMessage.ImportFailed ->
                        context.getString(R.string.err_import_folder_failed)
                    FolderMessage.SyncCancelled -> context.getString(R.string.lng_sync_cancelled)
                    is FolderMessage.Synced ->
                        context.getString(
                            R.string.lng_playlist_folder_synced,
                            message.result.created,
                            message.result.updated,
                            message.result.conflicts,
                            message.result.deleted,
                            message.result.missingSongs,
                        )
                    is FolderMessage.ChangesExported ->
                        context.getString(
                            R.string.lng_playlist_changes_exported,
                            message.changed,
                            message.deleted,
                        )
                }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            // On its own, as Android cuts long messages off.
            if (message is FolderMessage.Exported && !message.isClean) {
                Toast.makeText(context, R.string.lng_playlist_folder_not_clean, Toast.LENGTH_LONG)
                    .show()
            }
            if (message is FolderMessage.Synced && message.result.incomplete) {
                Toast.makeText(context, R.string.lng_sync_incomplete, Toast.LENGTH_LONG).show()
            }
            if (message is FolderMessage.ChangesExported && message.held > 0) {
                val held = context.getString(R.string.lng_playlist_changes_held, message.held)
                Toast.makeText(context, held, Toast.LENGTH_LONG).show()
            }
        }
    }
}

private fun Fragment.showQuestion(
    folderModel: PlaylistFolderViewModel,
    question: FolderQuestion,
): Dialog {
    val builder =
        when (question) {
            is FolderQuestion.Items -> buildItems(folderModel, question)
            is FolderQuestion.Conflicts -> buildConflicts(folderModel, question)
            is FolderQuestion.Deletions -> buildDeletions(folderModel, question)
        }
    return builder
        .setOnCancelListener { folderModel.cancel(question) }
        .show()
        .apply {
            // Too easy to do by accident.
            setCanceledOnTouchOutside(false)
        }
}

/** Let the user tick which items to import, and how. */
private fun Fragment.buildItems(
    folderModel: PlaylistFolderViewModel,
    question: FolderQuestion.Items,
): MaterialAlertDialogBuilder {
    val context = requireContext()
    val scan = question.scan
    val labels =
        mutableListOf(context.getString(R.string.lbl_import_folder_itself, scan.folder.name))
    val options = mutableListOf(question.wrap)
    if (scan.hasIds) {
        labels.add(context.getString(R.string.lbl_import_sync))
        options.add(question.sync)
    }
    val first = labels.size
    labels.addAll(scan.items.map { if (it.isFolder) "${it.name}/" else it.name })
    return MaterialAlertDialogBuilder(context)
        .setTitle(R.string.lbl_import_choose)
        .setMultiChoiceItems(
            labels.toTypedArray(),
            options.toBooleanArray() + question.checked,
        ) { _, which, isChecked ->
            when {
                which >= first -> question.checked[which - first] = isChecked
                which == 0 -> question.wrap = isChecked
                else -> question.sync = isChecked
            }
        }
        .setPositiveButton(R.string.lbl_import) { _, _ -> folderModel.answer(question) }
        .setNegativeButton(R.string.lbl_cancel) { _, _ -> folderModel.cancel(question) }
}

/** Ask how to handle playlists that were changed on both sides. */
private fun Fragment.buildConflicts(
    folderModel: PlaylistFolderViewModel,
    question: FolderQuestion.Conflicts,
): MaterialAlertDialogBuilder {
    val context = requireContext()
    val choices =
        listOf(
            PlaylistFolderSync.ConflictChoice.MERGE to R.string.lbl_sync_merge,
            PlaylistFolderSync.ConflictChoice.OVERWRITE to R.string.lbl_sync_overwrite,
            PlaylistFolderSync.ConflictChoice.SKIP to R.string.lbl_sync_skip,
        )
    val count = question.plan.conflicts.size
    return MaterialAlertDialogBuilder(context)
        .setTitle(context.resources.getQuantityString(R.plurals.fmt_sync_conflicts, count, count))
        .setSingleChoiceItems(
            choices.map { context.getString(it.second) }.toTypedArray(),
            choices.indexOfFirst { it.first == question.choice },
        ) { _, which ->
            question.choice = choices[which].first
        }
        .setPositiveButton(R.string.lbl_ok) { _, _ -> folderModel.answer(question) }
        .setNegativeButton(R.string.lbl_cancel) { _, _ -> folderModel.cancel(question) }
}

/** Ask which of the playlists that MediaMonkey no longer has to delete. */
private fun Fragment.buildDeletions(
    folderModel: PlaylistFolderViewModel,
    question: FolderQuestion.Deletions,
) =
    MaterialAlertDialogBuilder(requireContext())
        .setTitle(R.string.lbl_sync_delete_title)
        .setMultiChoiceItems(
            question.plan.missing.map { it.name.raw }.toTypedArray(),
            question.checked.copyOf(),
        ) { _, which, isChecked ->
            question.checked[which] = isChecked
        }
        .setPositiveButton(R.string.lbl_ok) { _, _ ->
            folderModel.answer(question, question.selected)
        }
        .setNegativeButton(R.string.lbl_sync_keep) { _, _ ->
            folderModel.answer(question, listOf())
        }
