/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistFolderExporter.kt is part of Auxio.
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
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.util.withUriAccess
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.playlist.ExportConfig
import org.oxycblt.musikr.playlist.ExternalPlaylistManager
import timber.log.Timber as L

/**
 * Exports a [Playlist] and all of its child playlists as nested folders of M3U8 files.
 *
 * Every playlist becomes a folder named after it. The playlist's own songs go into a file of the
 * same name inside that folder (also when it has no songs, so that it carries the playlist's IDs),
 * and its child playlists become sub-folders. [PlaylistFolderImporter] reads the same layout.
 */
class PlaylistFolderExporter
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val playlistTreeRepository: PlaylistTreeRepository,
    private val playlistSyncRepository: PlaylistSyncRepository,
) {
    private val externalPlaylistManager = ExternalPlaylistManager.from(context)

    /**
     * Export [playlist] and its descendants into the document tree at [treeUri].
     *
     * @param replace Whether to write into an existing folder of the same name, instead of creating
     *   a new "<name> (1)" folder next to it. Its other playlist files are removed, but only once
     *   everything was written.
     * @return What was exported, or null if the export failed.
     */
    suspend fun export(
        playlist: Playlist,
        treeUri: Uri,
        config: ExportConfig,
        replace: Boolean = false,
    ): Result? = context.withUriAccess(treeUri) { write(playlist, treeUri, config, replace) }

    private suspend fun write(
        playlist: Playlist,
        treeUri: Uri,
        config: ExportConfig,
        replace: Boolean,
    ): Result? {
        return try {
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val resolver = context.contentResolver
            val replaced =
                if (replace) {
                    val name = fileNameOf(playlist.name.raw)
                    PlaylistDocuments.listChildren(resolver, treeUri, rootId).find {
                        it.isFolder && it.name == name
                    }
                } else {
                    null
                }
            val links = playlistSyncRepository.links()
            val written = mutableListOf<PlaylistSyncLink>()
            val used = mutableSetOf<String>()
            val count =
                exportInto(
                    treeUri,
                    rootId,
                    playlist,
                    config,
                    mutableSetOf(),
                    replaced,
                    used,
                    links,
                    written,
                )
            // Only new playlists get a base here. For the others it is not known whether
            // MediaMonkey will take over what was exported.
            playlistSyncRepository.save(written.filter { it.playlistUid !in links })
            Result(count, replaced == null || clean(treeUri, replaced.id, used))
        } catch (e: Exception) {
            L.e("Unable to export $playlist as a folder")
            L.e(e.stackTraceToString())
            null
        }
    }

    /**
     * Remove what an earlier export left in the folder [folderId], except for the files and folders
     * in [used]. Everything is written by now, so an error here must not fail the export.
     *
     * @return Whether all of it could be removed.
     */
    private fun clean(treeUri: Uri, folderId: String, used: Set<String>): Boolean {
        var isClean = true
        try {
            PlaylistDocuments.clean(context.contentResolver, treeUri, folderId, used) {
                L.w("Unable to remove the old $it")
                isClean = false
            }
        } catch (e: Exception) {
            L.e("Unable to remove old playlist files")
            L.e(e.stackTraceToString())
            isClean = false
        }
        return isClean
    }

    /**
     * Write [playlist] into a folder inside [parentId].
     *
     * @param existing The folder of an earlier export to write into, or null to create one. Files
     *   and folders in it are used again if their names fit.
     * @param used Gets the IDs of all files and folders that were written.
     */
    private suspend fun exportInto(
        treeUri: Uri,
        parentId: String,
        playlist: Playlist,
        config: ExportConfig,
        seen: MutableSet<Playlist>,
        existing: PlaylistDocument?,
        used: MutableSet<String>,
        links: Map<Music.UID, PlaylistSyncLink>,
        written: MutableList<PlaylistSyncLink>,
    ): Int {
        if (!seen.add(playlist)) {
            return 0
        }
        val resolver = context.contentResolver
        val name = fileNameOf(playlist.name.raw)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        // The provider renames the folder to "<name> (1)" if one with this name already exists,
        // so nothing gets overwritten.
        val folderUri =
            existing?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it.id) }
                ?: requireNotNull(
                    DocumentsContract.createDocument(
                        resolver,
                        parentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        name,
                    ),
                ) {
                    "Unable to create a folder for $playlist"
                }
        val folderId = DocumentsContract.getDocumentId(folderUri)
        used.add(folderId)
        val old =
            if (existing != null) PlaylistDocuments.listChildren(resolver, treeUri, folderId)
            else listOf()
        // Every playlist gets its own file, even without songs, so that it carries its IDs.
        val fileUri =
            PlaylistDocuments.findUnused(old, "$name.m3u8", isFolder = false, used)?.let {
                DocumentsContract.buildDocumentUriUsingTree(treeUri, it.id)
            }
                ?: requireNotNull(
                    DocumentsContract.createDocument(resolver, folderUri, M3U8_MIME, "$name.m3u8"),
                ) {
                    "Unable to create a file for $playlist"
                }
        used.add(DocumentsContract.getDocumentId(fileUri))
        check(externalPlaylistManager.export(playlist, fileUri, config)) {
            "Unable to write $playlist"
        }
        val state = playlistSyncRepository.stateOf(playlist)
        val mmId = links[playlist.uid]?.mmId
        val ids =
            PlaylistIds(
                auxioId = playlist.uid.toString(),
                auxioParent = state.parentUid?.toString(),
                mmId = mmId,
                mmParent = state.parentUid?.let { links[it]?.mmId },
                library = playlistTreeRepository.isLibrary(playlist),
            )
        PlaylistSyncRepository.appendText(resolver, fileUri, ids.toLines())
        written.add(state.toLink(playlist.uid, mmId))
        var count = 1
        val children = withContext(Dispatchers.Main) { playlistTreeRepository.childrenOf(playlist) }
        for (child in children) {
            count +=
                exportInto(
                    treeUri,
                    folderId,
                    child,
                    config,
                    seen,
                    PlaylistDocuments.findUnused(
                        old,
                        fileNameOf(child.name.raw),
                        isFolder = true,
                        used,
                    ),
                    used,
                    links,
                    written,
                )
        }
        return count
    }

    /**
     * The outcome of an export.
     *
     * @param playlists The number of playlists exported.
     * @param isClean Whether nothing of a replaced export is left.
     */
    data class Result(val playlists: Int, val isClean: Boolean)

    companion object {
        /** Characters that are not allowed in file names on Android's FAT/exFAT or on Windows. */
        private val UNSAFE_CHARACTERS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        private val M3U8_MIME =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension("m3u8")
                ?: "application/octet-stream"

        /** Turn a playlist name into a name that is safe to use for a file or folder. */
        fun fileNameOf(name: String): String {
            val safe = name.replace(UNSAFE_CHARACTERS, "_").trim().trimEnd('.', ' ')
            return safe.ifEmpty { "_" }
        }
    }
}
