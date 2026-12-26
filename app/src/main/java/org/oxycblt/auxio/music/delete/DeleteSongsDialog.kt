/*
 * Copyright (c) 2026 Auxio Project
 * DeleteSongsDialog.kt is part of Auxio.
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

import android.app.Dialog
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.os.BundleCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch
import org.oxycblt.auxio.R
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.music.MusicViewModel
import org.oxycblt.auxio.music.auto.AutoPlaylist
import org.oxycblt.auxio.music.resolve
import org.oxycblt.auxio.music.resolveNames
import org.oxycblt.auxio.music.tree.PlaylistTreeRepository
import org.oxycblt.auxio.util.getPlural
import org.oxycblt.auxio.util.showToast
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import timber.log.Timber as L

/**
 * A dialog that asks how songs should be deleted: taken out of the playlist they are shown in, or
 * deleted from the device for good, which asks for a second confirmation.
 */
@AndroidEntryPoint
class DeleteSongsDialog : DialogFragment() {
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var playlistTreeRepository: PlaylistTreeRepository
    @Inject lateinit var songDeleter: SongDeleter
    private val musicModel: MusicViewModel by activityViewModels()
    private var deleteLauncher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var songs = listOf<Song>()
    private var playlist: Playlist? = null
    private var choice = 0
    private var started = false
    private var warning: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The system asks for consent itself before it deletes files it manages.
        deleteLauncher =
            registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                songDeleter.finish()
            }
        val library = musicRepository.library
        val args = requireArguments()
        songs =
            BundleCompat.getParcelableArrayList(args, KEY_SONGS, Music.UID::class.java)
                .orEmpty()
                // A selected playlist can hold the same song several times.
                .distinct()
                .mapNotNull { library?.findSong(it) }
        playlist =
            BundleCompat.getParcelable(args, KEY_PLAYLIST, Music.UID::class.java)
                ?.let { library?.findPlaylist(it) }
                // Automatic playlists cannot be edited.
                ?.takeUnless { it is AutoPlaylist }
        choice = savedInstanceState?.getInt(KEY_CHOICE) ?: 0
        started = savedInstanceState?.getBoolean(KEY_STARTED) ?: false
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { songDeleter.state.collect(::updateState) }
        }
    }

    override fun onStart() {
        super.onStart()
        if (songs.isEmpty()) {
            // The songs are gone, or the app was restarted and has not loaded them yet.
            dismiss()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // It is a plain dialog that would stay open otherwise.
        warning?.dismiss()
        warning = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_CHOICE, choice)
        outState.putBoolean(KEY_STARTED, started)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val playlist = playlist
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (playlist != null) {
            options.add(
                getString(R.string.fmt_delete_from_playlist, playlist.name.resolve(context)) to
                    ::removeFromPlaylist,
            )
        }
        options.add(getString(R.string.lbl_delete_from_device) to ::confirmDeviceDelete)
        choice = choice.coerceIn(options.indices)
        val dialog =
            MaterialAlertDialogBuilder(context)
                .setTitle(title())
                .setSingleChoiceItems(options.map { it.first }.toTypedArray(), choice) { _, which ->
                    choice = which
                }
                // Set below, as the dialog has to stay open while files are deleted.
                .setPositiveButton(R.string.lbl_delete, null)
                .setNegativeButton(R.string.lbl_cancel, null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                options[choice].second()
            }
            updateState(songDeleter.state.value)
        }
        return dialog
    }

    private fun title(): String {
        val context = requireContext()
        val song = songs.singleOrNull()
        return if (song != null) {
            getString(
                R.string.fmt_delete_song,
                song.name.resolve(context),
                song.artists.resolveNames(context),
            )
        } else {
            context.getPlural(R.plurals.fmt_delete_songs, songs.size)
        }
    }

    private fun updateState(state: SongDeleter.State) {
        if (started && state is SongDeleter.State.Idle) {
            dismissAllowingStateLoss()
            return
        }
        if (started && state is SongDeleter.State.NeedsConsent) {
            requestConsent(state.uris)
            return
        }
        // Another deletion may still be running after its dialog was closed.
        val deleting = started || state is SongDeleter.State.Deleting
        isCancelable = !deleting
        val dialog = dialog as? AlertDialog ?: return
        dialog.setTitle(if (deleting) getString(R.string.lng_deleting) else title())
        dialog.listView?.isEnabled = !deleting
        // These only exist once the dialog is shown.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !deleting
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = !deleting
    }

    private fun requestConsent(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val request = MediaStore.createDeleteRequest(requireContext().contentResolver, uris)
            deleteLauncher?.launch(IntentSenderRequest.Builder(request.intentSender).build())
            songDeleter.onConsentRequested()
        } catch (e: Exception) {
            L.e("Unable to ask for deleting ${uris.size} files: $e")
            requireContext().showToast(R.string.err_delete_failed)
            songDeleter.finish()
        }
    }

    private fun removeFromPlaylist() {
        val playlist = playlist ?: return
        val removed = songs.toSet()
        if (playlistTreeRepository.isLibrary(playlist)) {
            confirmLibraryRemove(playlist, removed)
            return
        }
        L.d("Removing ${removed.size} songs from $playlist")
        val context = requireContext().applicationContext
        // Outlives the dialog, like the other playlist edits.
        musicModel.removeFromPlaylists(listOf(playlist), removed)
        context.showToast(R.string.lng_deleted_from_playlist)
        dismiss()
    }

    private fun confirmLibraryRemove(playlist: Playlist, removed: Set<Song>) {
        // A library playlist has no songs of its own, so take the songs out of every playlist
        // below it that holds them.
        val uids = removed.mapTo(mutableSetOf()) { it.uid }
        val holders =
            playlistTreeRepository.descendantsOf(playlist).filter { child ->
                child.songs.any { it.uid in uids }
            }
        if (holders.isEmpty()) {
            dismiss()
            return
        }
        val context = requireContext()
        val names =
            holders.joinToString("\n") { holder ->
                (playlistTreeRepository.pathOf(holder) + holder).drop(1).joinToString(" › ") {
                    it.name.resolve(context)
                }
            }
        warning =
            MaterialAlertDialogBuilder(context)
                .setTitle(
                    getString(R.string.fmt_delete_from_playlist, playlist.name.resolve(context)),
                )
                .setMessage(getString(R.string.fmt_library_remove_from, names))
                .setPositiveButton(R.string.lbl_delete) { _, _ ->
                    L.d(
                        "Removing ${removed.size} songs from ${holders.size} playlists in $playlist",
                    )
                    musicModel.removeFromPlaylists(holders, removed)
                    context.applicationContext.showToast(R.string.lng_deleted_from_playlist)
                    dismiss()
                }
                .setNegativeButton(R.string.lbl_cancel, null)
                .show()
    }

    private fun confirmDeviceDelete() {
        val context = requireContext()
        val names = songs.take(MAX_NAMES).map { it.name.resolve(context) }.toMutableList()
        if (songs.size > MAX_NAMES) {
            names.add(context.getPlural(R.plurals.fmt_delete_more, songs.size - MAX_NAMES))
        }
        warning =
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.lbl_delete_from_device)
                .setMessage(
                    context.getPlural(R.plurals.fmt_delete_device_warning, songs.size) +
                        names.joinToString("\n", prefix = "\n\n"),
                )
                .setPositiveButton(R.string.lbl_delete) { _, _ -> deleteFromDevice() }
                .setNegativeButton(R.string.lbl_cancel, null)
                .show()
    }

    private fun deleteFromDevice() {
        if (songDeleter.delete(songs)) {
            started = true
            updateState(songDeleter.state.value)
        }
    }

    companion object {
        const val TAG = "DeleteSongsDialog"
        private const val KEY_SONGS = "songs"
        private const val KEY_PLAYLIST = "playlist"
        private const val KEY_CHOICE = "choice"
        private const val KEY_STARTED = "started"
        private const val MAX_NAMES = 5

        /**
         * Create a new instance.
         *
         * @param songs The [Song]s to delete.
         * @param playlist The [Playlist] the songs are shown in or played from, if any, which they
         *   can be removed from instead.
         */
        fun from(songs: List<Song>, playlist: Playlist?) =
            DeleteSongsDialog().apply {
                arguments =
                    Bundle().apply {
                        putParcelableArrayList(KEY_SONGS, ArrayList(songs.map { it.uid }))
                        putParcelable(KEY_PLAYLIST, playlist?.uid)
                    }
            }
    }
}
