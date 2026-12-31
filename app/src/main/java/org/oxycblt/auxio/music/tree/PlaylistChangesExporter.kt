/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistChangesExporter.kt is part of Auxio.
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

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.util.withUriAccess
import org.oxycblt.musikr.playlist.ExportConfig
import org.oxycblt.musikr.playlist.ExternalPlaylistManager
import timber.log.Timber as L

/**
 * Writes the playlists that differ from what MediaMonkey is known to have into a flat "changes"
 * folder, for MediaMonkey's "Apply phone changes" script. A change is sent again with every export
 * until a sync shows that it arrived.
 *
 * Each new or changed playlist becomes one M3U8 file with absolute paths, its IDs here and in
 * MediaMonkey, its parent's IDs, and its songs at the last sync (so MediaMonkey can merge).
 * Playlists deleted here since the last sync are listed in "_deleted.txt".
 */
class PlaylistChangesExporter
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val playlistSyncRepository: PlaylistSyncRepository,
    private val playlistTreeRepository: PlaylistTreeRepository,
) {
    private val externalPlaylistManager = ExternalPlaylistManager.from(context)

    /**
     * The outcome of an export.
     *
     * @param held The changed playlists that were not sent, see [ExportChoice.HOLD].
     */
    data class Result(val changed: Int, val deleted: Int, val held: Int)

    /**
     * Write the changes into a "changes" folder inside the document tree at [treeUri], replacing
     * the playlist files of an earlier one.
     */
    suspend fun export(treeUri: Uri): Result? = context.withUriAccess(treeUri) { write(treeUri) }

    private suspend fun write(treeUri: Uri): Result? {
        return try {
            val library = musicRepository.library ?: return null
            val resolver = context.contentResolver
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val existing =
                PlaylistDocuments.listChildren(resolver, treeUri, rootId).find {
                    it.isFolder && it.name == FOLDER_NAME
                }
            val folderUri =
                if (existing != null) {
                    PlaylistDocuments.clean(resolver, treeUri, existing.id)
                    // Also remove an old deletion list.
                    PlaylistDocuments.listChildren(resolver, treeUri, existing.id)
                        .filter { it.name == DELETED_NAME }
                        .forEach {
                            DocumentsContract.deleteDocument(
                                resolver,
                                DocumentsContract.buildDocumentUriUsingTree(treeUri, it.id),
                            )
                        }
                    DocumentsContract.buildDocumentUriUsingTree(treeUri, existing.id)
                } else {
                    requireNotNull(
                        DocumentsContract.createDocument(
                            resolver,
                            DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId),
                            DocumentsContract.Document.MIME_TYPE_DIR,
                            FOLDER_NAME,
                        ),
                    ) {
                        "Unable to create the changes folder"
                    }
                }

            val links = playlistSyncRepository.links()
            val songsByPath = library.songs.associateBy(PlaylistSyncRepository::pathOf)
            val sent = playlistSyncRepository.sent()
            val storages = Storages()
            var changed = 0
            var held = 0
            val usedNames = mutableSetOf<String>()
            for (playlist in library.playlists) {
                val state = playlistSyncRepository.stateOf(playlist)
                val link = links[playlist.uid]
                // The library flag is not part of the saved state, so library playlists are always
                // written. They hold no songs, so this costs little.
                val library = playlistTreeRepository.isLibrary(playlist)
                val lastSent = sent[playlist.uid]
                val choice =
                    if (library) {
                        ExportChoice.SEND
                    } else {
                        exportChoiceOf(
                            state,
                            link?.let(PlaylistState::of),
                            lastSent?.let(PlaylistState::of),
                            link?.mmId != null,
                        ) {
                            it !in songsByPath && !storages.isMounted(it)
                        }
                    }
                if (choice == ExportChoice.SKIP) {
                    continue
                }
                if (choice == ExportChoice.HOLD) {
                    L.w("Not sending ${state.name}, as some of its songs are not reachable")
                    held++
                    continue
                }
                // A new playlist starts with its own state, so that the base stays the same when it
                // is sent again.
                val base = link?.let(PlaylistState::of) ?: state
                val changeId =
                    changeIdAfter(
                        lastSent?.changeId,
                        repeated =
                            lastSent != null &&
                                PlaylistState.of(lastSent) == state &&
                                lastSent.library == library,
                        now = System.currentTimeMillis() / 1000,
                    ) {
                        UUID.randomUUID().toString()
                    }
                val stem = PlaylistFolderExporter.fileNameOf(state.name)
                var name = stem
                var n = 2
                while (!usedNames.add(name.lowercase())) {
                    name = "$stem (${n++})"
                }
                val fileUri =
                    requireNotNull(
                        DocumentsContract.createDocument(
                            resolver,
                            folderUri,
                            M3U8_MIME,
                            "$name.m3u8",
                        ),
                    ) {
                        "Unable to create a file for $playlist"
                    }
                check(externalPlaylistManager.export(playlist, fileUri, ABSOLUTE)) {
                    "Unable to write $playlist"
                }
                val ids =
                    PlaylistIds(
                        auxioId = playlist.uid.toString(),
                        auxioParent = state.parentUid?.toString(),
                        mmId = link?.mmId,
                        mmParent = state.parentUid?.let { links[it]?.mmId },
                        baseName = base.name,
                        // With tag info, so MediaMonkey can find songs whose paths differ.
                        base =
                            base.songs.map { path ->
                                songsByPath[path]?.let { EntryInfo.of(it).toBaseLine(path) } ?: path
                            },
                        library = library,
                        changeId = changeId,
                    )
                PlaylistSyncRepository.appendText(resolver, fileUri, ids.toLines())
                // An existing base only moves with a sync, once MediaMonkey has the change.
                if (link == null) {
                    playlistSyncRepository.save(listOf(state.toLink(playlist.uid, null)))
                }
                playlistSyncRepository.saveSent(state.toSent(playlist.uid, changeId, library))
                changed++
            }

            val deleted = links.values.filter { library.findPlaylist(it.playlistUid) == null }
            if (deleted.isNotEmpty()) {
                val uri =
                    requireNotNull(
                        DocumentsContract.createDocument(
                            resolver,
                            folderUri,
                            "text/plain",
                            DELETED_NAME,
                        ),
                    ) {
                        "Unable to create the deletion list"
                    }
                val text =
                    deleted.joinToString("") {
                        "${it.mmId ?: ""}\t${it.playlistUid}\t${it.name}\n"
                    }
                resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            }

            Result(changed, deleted.size, held)
        } catch (e: Exception) {
            L.e("Unable to export the playlist changes")
            L.e(e.stackTraceToString())
            null
        }
    }

    /** Tells which storages are mounted, asking the system once for each. */
    private class Storages {
        private val mounted = mutableMapOf<String, Boolean>()

        fun isMounted(path: String): Boolean {
            // As in "/storage/1234-ABCD".
            val storage = path.split("/").take(3).joinToString("/")
            return mounted.getOrPut(storage) {
                val state = Environment.getExternalStorageState(File(path))
                state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
            }
        }
    }

    companion object {
        /** The folder inside the picked one that the changes are written into. */
        const val FOLDER_NAME = "changes"
        private const val DELETED_NAME = "_deleted.txt"
        private val ABSOLUTE = ExportConfig(absolute = true, windowsPaths = false)
        private val M3U8_MIME =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension("m3u8")
                ?: "application/octet-stream"
    }
}
